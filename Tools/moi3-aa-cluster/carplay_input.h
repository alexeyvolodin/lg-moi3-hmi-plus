/* Included by the existing OMX helper in the opt-in CarPlay build only.
 * Owns receiver IPC, never the main CarPlay display or a network connection.
 */
#ifndef CLUSTER_CARPLAY_INPUT_H
#define CLUSTER_CARPLAY_INPUT_H
#include "carplay_stream.h"
#include <fcntl.h>
#include <stddef.h>
#ifndef CARPLAY_SOCKET_PATH
#define CARPLAY_SOCKET_PATH "/run/aid-map.sock"
#endif
static int live_socket=-1,carplay_peer=-1;
static dev_t carplay_socket_dev;static ino_t carplay_socket_ino;
static struct carplay_stream carplay;
static unsigned char carplay_payload[CARPLAY_MAX_BYTES];
static const char *live_path=CARPLAY_SOCKET_PATH;
static void close_live(void){
 if(carplay_peer>=0){close(carplay_peer);carplay_peer=-1;}
 if(live_socket>=0){
  close(live_socket);live_socket=-1;struct stat st;
  if(!lstat(live_path,&st)&&S_ISSOCK(st.st_mode)&&st.st_dev==carplay_socket_dev&&st.st_ino==carplay_socket_ino)unlink(live_path);
 }
}
static int open_live(void){
 struct sockaddr_un address={0};address.sun_family=AF_UNIX;
 if(strlen(live_path)>=sizeof(address.sun_path)){fprintf(stderr,"FAIL CarPlay socket path\n");exit(2);}
 strcpy(address.sun_path,live_path);
 int fd=socket(AF_UNIX,SOCK_STREAM|SOCK_NONBLOCK|SOCK_CLOEXEC,0);
 if(fd<0){perror("CarPlay socket");exit(2);}
 /* The receiver's fixed collector contract is mode0600, UID986:GID44. The
  * supervisor applies ownership and the receiver-readable SMACK label. */
 mode_t mask=umask(0077);int code=bind(fd,(struct sockaddr*)&address,sizeof(address));umask(mask);
 if(code){perror("CarPlay bind (existing owner retained)");close(fd);exit(2);}
 struct stat st;if(lstat(live_path,&st)){perror("CarPlay socket identity");close(fd);exit(2);}
 carplay_socket_dev=st.st_dev;carplay_socket_ino=st.st_ino;live_socket=fd;
 if(listen(fd,1)){perror("CarPlay listen");exit(2);}
 memset(&carplay,0,sizeof(carplay));carplay.payload=carplay_payload;
 printf("LIVE_READY path=%s provider=carplay secondary=1\n",live_path);return fd;
}
static int carplay_peer_verified(int fd){
 struct ucred peer;socklen_t length=sizeof(peer);
 if(getsockopt(fd,SOL_SOCKET,SO_PEERCRED,&peer,&length)||length!=sizeof(peer)||peer.uid!=986)return 0;
 char label[64]={0};length=sizeof(label);
 if(getsockopt(fd,SOL_SOCKET,SO_PEERSEC,label,&length)||length>sizeof(label))return 0;
 if(length&&label[length-1]==0)length--;
 if(length!=12||memcmp(label,"carplay::app",12))return 0;
 char proc[64],exe[256];snprintf(proc,sizeof(proc),"/proc/%ld/exe",(long)peer.pid);
 ssize_t bytes=readlink(proc,exe,sizeof(exe)-1);if(bytes<0)return 0;exe[bytes]=0;
 return !strcmp(exe,"/lge/app_rw/smartlink/carplay/carplay");
}
static int read_live(struct App *app,struct Record *record,unsigned char *data){
 if(carplay_peer<0){
  int fd=accept4(live_socket,NULL,NULL,SOCK_NONBLOCK|SOCK_CLOEXEC);
  if(fd<0){if(errno!=EAGAIN&&errno!=EWOULDBLOCK&&errno!=EINTR){perror("CarPlay accept");exit(8);}return -1;}
  if(!carplay_peer_verified(fd)){close(fd);fprintf(stderr,"CARPLAY_PEER_REJECTED\n");return -1;}
  carplay_peer=fd;memset(&carplay,0,sizeof(carplay));carplay.payload=carplay_payload;
  puts("CARPLAY_SECONDARY_PEER_VERIFIED");
 }
 /* Read exactly one bounded record, preserving arbitrary stream fragmentation.
  * Never read beyond it: codec storage stays valid until the caller consumes it. */
 unsigned char bytes[16384];
 for(unsigned batch=0;batch<8;batch++){
  size_t wanted=carplay.header_used<CARPLAY_HEADER_BYTES?CARPLAY_HEADER_BYTES-carplay.header_used:carplay.size-carplay.payload_used;
  if(wanted>sizeof(bytes))wanted=sizeof(bytes);
  ssize_t n=recv(carplay_peer,bytes,wanted,MSG_DONTWAIT);
  if(n<0&&(errno==EAGAIN||errno==EWOULDBLOCK||errno==EINTR))return -1;
  if(n<=0){
   if(carplay.header_used||carplay.payload_used){fprintf(stderr,"FAIL truncated CarPlay secondary record\n");exit(8);}
   close(carplay_peer);carplay_peer=-1;app->carplay_partial_record=0;reset_live_session(app);puts("CARPLAY_SECONDARY_DISCONNECTED");return -1;
  }
  size_t consumed;int event=carplay_feed(&carplay,bytes,(size_t)n,&consumed);
  app->carplay_partial_record=carplay.header_used!=0||carplay.payload_used!=0;
  if(event<0||consumed!=(size_t)n){fprintf(stderr,"FAIL CarPlay secondary protocol\n");exit(8);}
  if(!event||event==4)continue;
  if(event==3){reset_live_session(app);puts("LIVE_WAITING_NEXT_SESSION");return -1;}
  if(event==1){
   if(app->live_started)reset_live_session(app);
   app->live_started=1;app->live_codec=1;
   puts("CARPLAY_SECONDARY_START width=1280 height=480 surface=7005");
  }
  memcpy(data,carplay.payload,carplay.size);
  *record=(struct Record){event==1?1U:0U,carplay.size,0,0,carplay.pts/1000};return 1;
 }
 return -1;
}
#endif
