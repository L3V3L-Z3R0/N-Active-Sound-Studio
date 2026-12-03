#include <stdio.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <errno.h>
#include <time.h>
#include <sched.h>
#include <sys/stat.h>
#include <sys/vfs.h>
#include <sys/resource.h>
#include "package_identity.h"
#define CGROUP_SUPER_MAGIC 0x27e0eb
static const char *ROOT_TASKS="/dev/cpuctl/tasks";
static unsigned long long app_pid,audio_tid,app_start,audio_start;static const char *boot_id;static unsigned app_uid;
static int number(const char *s,unsigned long long *out){char *end;errno=0;unsigned long long n=strtoull(s,&end,10);if(errno||!s[0]||s[0]=='-'||*end)return 0;*out=n;return 1;}
static int task(const char *text,unsigned long long pid,unsigned long long stamp,int audio){
 char b[4096];if(strlen(text)>=sizeof b)return 0;strcpy(b,text);char *start=strchr(b,'('),*end=strrchr(b,')');if(!start||!end||end<=start)return 0;*start=0;char *tail;unsigned long long p=strtoull(b,&tail,10);while(*tail==' ')tail++;if(*tail||p!=pid)return 0;*end=0;if(audio&&strcmp(start+1,"active-sound-na"))return 0;
 char *save=0,*token=strtok_r(end+1," \r\n",&save);int i=0;while(token){if(i==19){unsigned long long n;return number(token,&n)&&n==stamp;}i++;token=strtok_r(0," \r\n",&save);}return 0;
}
static int read_text(const char *path,char *b,size_t size){int fd=open(path,O_RDONLY|O_CLOEXEC);if(fd<0)return -1;ssize_t n=read(fd,b,size-1);close(fd);if(n<0||(size_t)n==size-1)return -1;b[n]=0;return (int)n;}
static int identity(void){char path[256],b[4096];if(read_text("/proc/sys/kernel/random/boot_id",b,sizeof b)<0)return -1;b[strcspn(b,"\r\n")]=0;if(strcmp(b,boot_id))return -1;
 snprintf(path,sizeof path,"/proc/%llu/stat",app_pid);if(read_text(path,b,sizeof b)<0)return errno==ENOENT?0:-1;if(!task(b,app_pid,app_start,0))return -1;snprintf(path,sizeof path,"/proc/%llu/cmdline",app_pid);if(read_text(path,b,sizeof b)<0||strcmp(b,"com.grandeur5w.activesound"))return -1;
 snprintf(path,sizeof path,"/proc/%llu/status",app_pid);if(read_text(path,b,sizeof b)<0)return -1;char *uid=strstr(b,"\nUid:");unsigned a,c,d,e;if(!uid||sscanf(uid,"\nUid: %u %u %u %u",&a,&c,&d,&e)!=4||a!=app_uid||c!=app_uid||d!=app_uid||e!=app_uid)return -1;
 snprintf(path,sizeof path,"/proc/%llu/task/%llu/stat",app_pid,audio_tid);if(read_text(path,b,sizeof b)<0)return errno==ENOENT?0:-1;return task(b,audio_tid,audio_start,1)?1:-1;
}
static int group(void){char path[256],b[1024];snprintf(path,sizeof path,"/proc/%llu/task/%llu/cgroup",app_pid,audio_tid);if(read_text(path,b,sizeof b)<0)return -1;if(strstr(b,":cpu:/apps\n"))return 1;if(strstr(b,":cpu:/\n"))return 2;return 3;}
static int control_file(const char *path){int fd=open(path,O_WRONLY|O_CLOEXEC|O_NOFOLLOW);if(fd<0)return -1;struct stat st;struct statfs fs;if(fstat(fd,&st)||!S_ISREG(st.st_mode)||fstatfs(fd,&fs)||fs.f_type!=CGROUP_SUPER_MAGIC){close(fd);return -1;}return fd;}
static int move_to(const char *path){if(identity()!=1)return 0;int fd=control_file(path);if(fd<0)return 0;char b[32];int n=snprintf(b,sizeof b,"%llu\n",audio_tid);ssize_t done=write(fd,b,(size_t)n);close(fd);return done==n;}

int main(int argc,char **argv){
 if(argc!=8||geteuid()!=0||(strcmp(argv[1],"--claim")&&strcmp(argv[1],"--check")))return 10;
 boot_id=argv[2];unsigned long long issued=0;
 if(!number(argv[3],&app_pid)||!number(argv[4],&audio_tid)||!number(argv[5],&app_start)||!number(argv[6],&audio_start)||!number(argv[7],&issued)||app_pid<2||audio_tid<2)return 11;
 struct timespec ts;if(clock_gettime((clockid_t)7,&ts))return 12;
 unsigned long long now=(unsigned long long)ts.tv_sec*1000+ts.tv_nsec/1000000;
 if(now<issued||now-issued>2000)return 13;
 for(int fd=3;fd<1024;fd++)close(fd);
 if(!asd_package_uid(&app_uid)||identity()!=1||sched_getscheduler((pid_t)audio_tid)!=SCHED_OTHER)return 14;
 errno=0;int nice=getpriority(PRIO_PROCESS,(id_t)audio_tid);if(errno||nice!=-19)return 15;
 int before=group();if(before!=1&&before!=2)return 16;
 if(!strcmp(argv[1],"--check")){printf("{\"event\":\"own_cpu_check\",\"pid\":%llu,\"tid\":%llu,\"group\":%d,\"writes\":0}\n",app_pid,audio_tid,before);return 0;}
 int moved=before==1?move_to(ROOT_TASKS):0;int after=group();
 printf("{\"event\":\"own_cpu_claim\",\"pid\":%llu,\"tid\":%llu,\"beforeGroup\":%d,\"afterGroup\":%d,\"moved\":%d,\"nice\":%d}\n",app_pid,audio_tid,before,after,moved,nice);
 return after==2?0:17;
}
