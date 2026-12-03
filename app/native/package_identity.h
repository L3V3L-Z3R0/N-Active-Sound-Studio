#ifndef ASD_PACKAGE_IDENTITY_H
#define ASD_PACKAGE_IDENTITY_H
#include <stdio.h>
#include <string.h>
#include <stdlib.h>
#include <errno.h>
#include <fcntl.h>
#include <unistd.h>
#include <sys/stat.h>
#define ASD_PACKAGE "com.grandeur5w.activesound"
/* Bind the installed package registry to its actual private directory owner.
 * No caller-selected UID, package or path; user 0/API19 app UIDs only. */
static inline int asd_uid_range(unsigned long n){return n>=10000&&n<=19999;}
static inline int asd_registry_row(const char *line,unsigned *uid,char *dir,size_t cap){
 char package[256],value[32],debug[32],path[512],*end;unsigned long n;
 if(!line||strlen(line)>2047||sscanf(line,"%255s %31s %31s %511s",package,value,debug,path)!=4||strcmp(package,ASD_PACKAGE))return 0;
 for(const char *p=value;*p;p++)if(*p<'0'||*p>'9')return -1;
 errno=0;n=strtoul(value,&end,10);if(errno||*end||!asd_uid_range(n))return -1;
 if(strcmp(path,"/data/data/" ASD_PACKAGE)&&strcmp(path,"/data/user/0/" ASD_PACKAGE))return -1;
 if(strlen(path)+1>cap)return -1;*uid=(unsigned)n;strcpy(dir,path);return 1;
}
static inline int asd_directory_owner(unsigned registry_uid,unsigned directory_uid,int directory,int symlink){return asd_uid_range(registry_uid)&&registry_uid==directory_uid&&directory&&!symlink;}
static inline int asd_package_uid(unsigned *uid){
 int fd=open("/data/system/packages.list",O_RDONLY|O_CLOEXEC|O_NOFOLLOW);if(fd<0)return 0;
 struct stat st;if(fstat(fd,&st)||!S_ISREG(st.st_mode)||(st.st_uid!=0&&st.st_uid!=1000)||(st.st_mode&S_IWOTH)||st.st_size<1||st.st_size>512*1024){close(fd);return 0;}
 FILE *in=fdopen(fd,"r");if(!in){close(fd);return 0;}char line[2048],dir[512];unsigned found=0;int matches=0,ok=1;size_t total=0;
 while(fgets(line,sizeof line,in)){size_t n=strlen(line);total+=n;if(total>512*1024||!n||line[n-1]!='\n'){ok=0;break;}unsigned candidate=0;int r=asd_registry_row(line,&candidate,dir,sizeof dir);if(r<0){ok=0;break;}if(r==1){struct stat d;if(++matches!=1||lstat(dir,&d)||!asd_directory_owner(candidate,d.st_uid,S_ISDIR(d.st_mode),S_ISLNK(d.st_mode))){ok=0;break;}found=candidate;}}
 if(ferror(in))ok=0;fclose(in);if(!ok||matches!=1)return 0;*uid=found;return 1;
}
#endif
