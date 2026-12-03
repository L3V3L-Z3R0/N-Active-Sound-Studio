#ifndef _GNU_SOURCE
#define _GNU_SOURCE 1
#endif
#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <string.h>
#include <errno.h>
#include <fcntl.h>
#include <unistd.h>
#include <signal.h>
#include <time.h>
#include <limits.h>
#include <sys/mman.h>
#include <sys/wait.h>
#include <sys/stat.h>
#include "package_identity.h"
#ifndef MIXER_OWNER_SELFTEST
#include <sched.h>
#include <sys/resource.h>
#include <sys/vfs.h>
#endif
#define CGROUP_MAGIC 0x27e0eb
#define MAX_HOLD_NS 18000000000000ULL
typedef struct {unsigned long long pid,tid,start,tstart;unsigned uid;const char *cmd,*comm;} Owner;
typedef struct {volatile int armed,attempted,applied,stop,restored,failed;} Shared;
static volatile sig_atomic_t stopping;
static void stop_signal(int n){(void)n;stopping=1;}
static uint64_t now_ns(void){struct timespec t;
#ifdef MIXER_OWNER_SELFTEST
 if(clock_gettime(CLOCK_MONOTONIC,&t))return 0;
#else
 if(clock_gettime((clockid_t)7,&t))return 0;
#endif
 return (uint64_t)t.tv_sec*1000000000ULL+(uint64_t)t.tv_nsec;}
static void pause_ms(int ms){struct timespec t={ms/1000,(ms%1000)*1000000};while(nanosleep(&t,&t)&&errno==EINTR&&!stopping){}}
static int number(const char *s,unsigned long long *out){if(!s||!*s)return 0;for(const char *p=s;*p;p++)if(*p<'0'||*p>'9')return 0;char *end;errno=0;unsigned long long n=strtoull(s,&end,10);if(errno||*end)return 0;*out=n;return 1;}
static int boot_ok(const char *s){if(!s||strlen(s)!=36)return 0;for(int i=0;i<36;i++){if(i==8||i==13||i==18||i==23){if(s[i]!='-')return 0;}else if(!((s[i]>='0'&&s[i]<='9')||(s[i]>='a'&&s[i]<='f')))return 0;}return 1;}
static int mixer_comm(const char *s){if(!s||strncmp(s,"AudioOut_",9)||strlen(s)<10||strlen(s)>15)return 0;for(const char *p=s+9;*p;p++)if(!((*p>='0'&&*p<='9')||(*p>='a'&&*p<='f')||(*p>='A'&&*p<='F')))return 0;return 1;}
static int task(const char *text,unsigned long long pid,unsigned long long stamp,const char *comm){char b[4096];if(!text||strlen(text)>=sizeof b)return 0;strcpy(b,text);char *a=strchr(b,'('),*z=strrchr(b,')');if(!a||!z||z<=a||a==b)return 0;*a=0;char *space=strchr(b,' ');if(!space)return 0;*space=0;unsigned long long n;if(!number(b,&n)||n!=pid)return 0;for(char *p=space+1;p<a;p++)if(*p!=' ')return 0;*z=0;if(comm&&strcmp(a+1,comm))return 0;char *save=0,*t=strtok_r(z+1," \r\n",&save);for(int i=0;t;i++,t=strtok_r(0," \r\n",&save))if(i==19)return number(t,&n)&&n==stamp;return 0;}
static int uid_ok(const char *text,unsigned expected){const char *p=strstr(text,"\nUid:");unsigned a,b,c,d;return p&&sscanf(p,"\nUid: %u %u %u %u",&a,&b,&c,&d)==4&&a==expected&&b==expected&&c==expected&&d==expected;}
/* 0 old target gone; 1 already original; 2 restore owned root group; -1 foreign. */
static int decision(int identity,int group){if(identity==0)return 0;if(identity!=1)return -1;if(group==1)return 1;if(group==2)return 2;return -1;}
#ifndef MIXER_OWNER_SELFTEST
static const char *ROOT_TASKS="/dev/cpuctl/tasks",*APP_TASKS="/dev/cpuctl/apps/tasks",*LOCK="/data/local/tmp/asd-mixer-cpu-guard.lock";
static Owner mixer,borrower;static const char *boot_id;static Shared *shared;static int lock_fd=-1;static dev_t cg_dev;static ino_t root_ino,apps_ino;
static int read_text(const char *path,char *b,size_t cap){int f=open(path,O_RDONLY|O_CLOEXEC|O_NOFOLLOW);if(f<0)return -1;ssize_t n=read(f,b,cap-1);int e=errno;close(f);errno=e;if(n<0)return -1;if((size_t)n==cap-1){errno=EOVERFLOW;return -1;}b[n]=0;return (int)n;}
static int identity(const Owner *o){char p[256],b[4096];if(read_text("/proc/sys/kernel/random/boot_id",b,sizeof b)<0)return -1;b[strcspn(b,"\r\n")]=0;if(strcmp(b,boot_id))return -1;
 snprintf(p,sizeof p,"/proc/%llu/stat",o->pid);if(read_text(p,b,sizeof b)<0)return errno==ENOENT?0:-1;if(!task(b,o->pid,o->start,0))return -1;
 snprintf(p,sizeof p,"/proc/%llu/cmdline",o->pid);if(read_text(p,b,sizeof b)<0||strcmp(b,o->cmd))return -1;
 snprintf(p,sizeof p,"/proc/%llu/status",o->pid);if(read_text(p,b,sizeof b)<0||!uid_ok(b,o->uid))return -1;
 snprintf(p,sizeof p,"/proc/%llu/task/%llu/stat",o->pid,o->tid);if(read_text(p,b,sizeof b)<0)return errno==ENOENT?0:-1;return task(b,o->tid,o->tstart,o->comm)?1:-1;}
static int group(void){char p[256],b[1024];snprintf(p,sizeof p,"/proc/%llu/task/%llu/cgroup",mixer.pid,mixer.tid);if(read_text(p,b,sizeof b)<0)return -1;char *save=0;for(char *line=strtok_r(b,"\n",&save);line;line=strtok_r(0,"\n",&save)){char *a=strchr(line,':');if(!a)continue;char *z=strchr(a+1,':');if(!z)continue;*z=0;if(strcmp(a+1,"cpu"))continue;if(!strcmp(z+1,"/apps"))return 1;if(!strcmp(z+1,"/"))return 2;return 3;}return -1;}
static int control_file(const char *path,int pin){int f=open(path,O_WRONLY|O_CLOEXEC|O_NOFOLLOW);if(f<0)return -1;struct stat st;struct statfs fs;if(fstat(f,&st)||!S_ISREG(st.st_mode)||fstatfs(f,&fs)||fs.f_type!=CGROUP_MAGIC){close(f);return -1;}if(pin&&(st.st_dev!=cg_dev||st.st_ino!=(path==ROOT_TASKS?root_ino:apps_ino))){close(f);return -1;}return f;}
static int controls(void){int a=control_file(ROOT_TASKS,0),b=control_file(APP_TASKS,0);if(a<0||b<0){if(a>=0)close(a);if(b>=0)close(b);return 0;}struct stat x,y;int ok=!fstat(a,&x)&&!fstat(b,&y)&&x.st_dev==y.st_dev&&x.st_ino!=y.st_ino;close(a);close(b);if(ok){cg_dev=x.st_dev;root_ino=x.st_ino;apps_ino=y.st_ino;}return ok;}
static int policy_ok(void){if(sched_getscheduler((pid_t)mixer.tid)!=SCHED_OTHER)return 0;errno=0;int n=getpriority(PRIO_PROCESS,(id_t)mixer.tid);return !errno&&n==-19;}
static int move_to(const char *path,int claiming){if(identity(&mixer)!=1||(claiming&&identity(&borrower)!=1))return 0;int f=control_file(path,1);if(f<0)return 0;if(identity(&mixer)!=1||(claiming&&(identity(&borrower)!=1||!policy_ok()||group()!=1))){close(f);return 0;}if(claiming){shared->attempted=1;__sync_synchronize();}char b[32];int n=snprintf(b,sizeof b,"%llu\n",mixer.tid);ssize_t done;do{done=write(f,b,(size_t)n);}while(done<0&&errno==EINTR);close(f);return done==n;}
static void release_lock(void){if(lock_fd<0)return;struct stat a,b;if(!fstat(lock_fd,&a)&&!lstat(LOCK,&b)&&S_ISREG(b.st_mode)&&a.st_dev==b.st_dev&&a.st_ino==b.st_ino)unlink(LOCK);}
static int restore(void){int alive=identity(&mixer),g=alive==1?group():-1,d=decision(alive,g),ok=d==0||d==1;if(d==2&&shared->attempted)ok=move_to(APP_TASKS,0)&&identity(&mixer)==1&&group()==1;if(ok){shared->restored=1;__sync_synchronize();shared->armed=0;release_lock();}else shared->failed=1;return ok;}
static int valid_hold(uint64_t deadline,pid_t parent){uint64_t n=now_ns();return n&&n<deadline&&!stopping&&!shared->stop&&(parent==0||getppid()==parent)&&identity(&borrower)==1&&identity(&mixer)==1&&policy_ok();}
/* Sole writer: independent child owns both claim and restoration, eliminating a parent/child late-write race. */
static void watchdog(uint64_t deadline,pid_t parent){stopping=0;while(!shared->armed&&!shared->stop&&!stopping&&getppid()==parent)pause_ms(10);
 int moved=0;if(shared->armed&&valid_hold(deadline,parent)&&group()==1){moved=move_to(ROOT_TASKS,1)&&group()==2;shared->applied=moved;__sync_synchronize();}
 printf("{\"event\":\"apply\",\"ok\":%d,\"group\":%d,\"mixerTid\":%llu}\n",moved,identity(&mixer)==1?group():0,mixer.tid);
 if(moved)while(valid_hold(deadline,parent)&&group()==2)pause_ms(100);
 int ok=restore();printf("{\"event\":\"restore\",\"restored\":%d,\"group\":%d,\"watchdog\":%d}\n",ok,identity(&mixer)==1?group():0,getpid());fflush(stdout);_exit(ok?0:30);}
static int reap(pid_t child,int *status,unsigned ms){uint64_t n=now_ns(),end=n+(uint64_t)ms*1000000ULL;for(;;){pid_t w=waitpid(child,status,WNOHANG);if(w==child)return 1;if(w<0&&errno!=EINTR)return 0;n=now_ns();if(!n||n>=end)return 0;pause_ms(20);}}
int main(int argc,char **argv){setvbuf(stdout,0,_IOLBF,0);if(argc!=12||geteuid()!=0)return 10;int hold=!strcmp(argv[1],"--hold");if(!hold&&strcmp(argv[1],"--check"))return 11;boot_id=argv[2];if(!boot_ok(boot_id)||!mixer_comm(argv[11]))return 12;
 mixer.uid=1013;mixer.cmd="/system/bin/mediaserver";mixer.comm=argv[11];if(!asd_package_uid(&borrower.uid))return 12;borrower.cmd="com.grandeur5w.activesound";borrower.comm="active-sound-na";
 if(!number(argv[3],&mixer.pid)||!number(argv[4],&mixer.tid)||!number(argv[5],&mixer.start)||!number(argv[6],&mixer.tstart)||!number(argv[7],&borrower.pid)||!number(argv[8],&borrower.tid)||!number(argv[9],&borrower.start)||!number(argv[10],&borrower.tstart)||mixer.pid<2||mixer.tid<2||borrower.pid<2||borrower.tid<2||mixer.pid>INT_MAX||mixer.tid>INT_MAX||borrower.pid>INT_MAX||borrower.tid>INT_MAX||!mixer.start||!mixer.tstart||!borrower.start||!borrower.tstart)return 12;
 for(int f=3;f<1024;f++)close(f);signal(SIGCHLD,SIG_DFL);signal(SIGTERM,stop_signal);signal(SIGINT,stop_signal);signal(SIGHUP,stop_signal);signal(SIGPIPE,SIG_IGN);
 if(identity(&mixer)!=1||identity(&borrower)!=1||group()!=1||sched_getscheduler((pid_t)mixer.tid)!=SCHED_OTHER)return 13;errno=0;int nice=getpriority(PRIO_PROCESS,(id_t)mixer.tid);if(errno||nice!=-19)return 14;if(!controls())return 15;
 if(!hold){printf("{\"event\":\"check\",\"ok\":true,\"writes\":0,\"group\":1,\"mixerTid\":%llu,\"borrowerTid\":%llu}\n",mixer.tid,borrower.tid);return 0;}
 lock_fd=open(LOCK,O_RDWR|O_CREAT|O_EXCL|O_CLOEXEC|O_NOFOLLOW,0600);if(lock_fd<0)return 16;struct stat st;if(fstat(lock_fd,&st)||!S_ISREG(st.st_mode)||st.st_uid!=0||st.st_nlink!=1){close(lock_fd);return 16;}
 dprintf(lock_fd,"%s %llu %llu %llu %llu %llu %llu %d\n",boot_id,mixer.pid,mixer.tid,mixer.start,mixer.tstart,borrower.pid,borrower.tid,getpid());
 shared=mmap(0,sizeof *shared,PROT_READ|PROT_WRITE,MAP_SHARED|MAP_ANONYMOUS,-1,0);if(shared==MAP_FAILED){release_lock();close(lock_fd);return 17;}memset(shared,0,sizeof *shared);uint64_t began=now_ns();if(!began){release_lock();return 18;}pid_t parent=getpid(),child=fork();if(child<0){release_lock();return 19;}if(!child)watchdog(began+MAX_HOLD_NS,parent);
 printf("{\"event\":\"begin\",\"parent\":%d,\"watchdog\":%d,\"mixerPid\":%llu,\"mixerTid\":%llu,\"borrowerPid\":%llu,\"borrowerTid\":%llu}\n",parent,child,mixer.pid,mixer.tid,borrower.pid,borrower.tid);shared->armed=1;__sync_synchronize();
 int status=0,reaped=0;while(valid_hold(began+MAX_HOLD_NS,0)){pid_t w=waitpid(child,&status,WNOHANG);if(w==child){reaped=1;break;}if(w<0&&errno!=EINTR)break;pause_ms(100);}shared->stop=1;__sync_synchronize();if(!reaped)reaped=reap(child,&status,5000);
 /* A reaped/dead watchdog cannot race this fallback. A live watchdog is never killed. */
 if(reaped&&!shared->restored)restore();int restored=shared->restored,g=identity(&mixer)==1?group():0;if(restored)release_lock();
 printf("{\"event\":\"end\",\"applied\":%d,\"restored\":%d,\"group\":%d,\"watchdogReaped\":%d,\"watchdogStatus\":%d}\n",shared->applied,restored,g,reaped,status);close(lock_fd);return shared->applied&&restored&&reaped&&WIFEXITED(status)&&WEXITSTATUS(status)==0?0:20;}
#endif

