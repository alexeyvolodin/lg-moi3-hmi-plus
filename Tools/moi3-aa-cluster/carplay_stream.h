/* CarPlay secondary receiver IPC. This is not the encrypted AirPlay transport.
 * Network negotiation/decryption belongs to the exact-firmware receiver.
 * Wire: AIDM, BE16 version/type, BE64 generation/PTS(ns), BE32 size/w/h/flags.
 * Bounded incremental parsing; a damaged prediction chain requires a new config.
 */
#ifndef CLUSTER_CARPLAY_STREAM_H
#define CLUSTER_CARPLAY_STREAM_H
#include <stdint.h>
#include <stddef.h>
#include <string.h>
#define CARPLAY_HEADER_BYTES 40U
#define CARPLAY_MAX_BYTES 1048576U
struct carplay_bits {const unsigned char *p;size_t bytes,bit;int error;};
static inline unsigned carplay_bits(struct carplay_bits *b,unsigned n){
 unsigned v=0;if(n>32||b->bit+n>b->bytes*8){b->error=1;return 0;}
 while(n--){v=(v<<1)|((b->p[b->bit/8]>>(7-b->bit%8))&1);b->bit++;}return v;
}
static inline unsigned carplay_ue(struct carplay_bits *b){
 unsigned zeros=0;while(!b->error&&!carplay_bits(b,1)){if(++zeros>24){b->error=1;return 0;}}
 return ((1U<<zeros)-1)+carplay_bits(b,zeros);
}
static inline int carplay_se(struct carplay_bits *b){unsigned v=carplay_ue(b);return v&1?(int)((v+1)/2):-(int)(v/2);}
static inline int carplay_sps(const unsigned char *p,size_t n){
 /* Accept the two common 4:2:0 progressive profiles; reject unsupported syntax
  * rather than letting an unexpected coded geometry reach the OMX component. */
 unsigned char rbsp[4096];size_t used=0;unsigned zeros=0;
 if(n<5||n>sizeof(rbsp)||p[0]!=0x67)return -1;
 for(size_t i=1;i<n;i++){
  if(zeros==2&&p[i]==3){if(i+1==n||p[i+1]>3)return -1;zeros=0;continue;}
  rbsp[used++]=p[i];zeros=p[i]==0?zeros+1:0;
 }
 struct carplay_bits b={rbsp,used,0,0};unsigned profile=carplay_bits(&b,8);
 carplay_bits(&b,8);carplay_bits(&b,8);if(carplay_ue(&b)>31)return -1;
 if(profile==100||profile==110||profile==122||profile==244||profile==44||profile==83||profile==86||profile==118||profile==128){
  if(carplay_ue(&b)!=1||carplay_ue(&b)!=0||carplay_ue(&b)!=0)return -1;
  carplay_bits(&b,1);
  if(carplay_bits(&b,1))for(unsigned i=0;i<8;i++)if(carplay_bits(&b,1)){
   int last=8,next=8;for(unsigned j=0;j<(i<6?16U:64U);j++){if(next)next=(last+carplay_se(&b)+256)%256;last=next?next:last;}
  }
 }else if(profile!=66&&profile!=77&&profile!=88)return -1;
 if(carplay_ue(&b)>12)return -1;
 unsigned poc=carplay_ue(&b);
 if(poc==0){if(carplay_ue(&b)>12)return -1;}
 else if(poc==1){carplay_bits(&b,1);carplay_se(&b);carplay_se(&b);unsigned count=carplay_ue(&b);if(count>255)return -1;while(count--)carplay_se(&b);}
 else if(poc!=2)return -1;
 if(carplay_ue(&b)>16)return -1;
 carplay_bits(&b,1);unsigned w=carplay_ue(&b),h=carplay_ue(&b);
 if(w!=79||h!=29||!carplay_bits(&b,1))return -1;
 carplay_bits(&b,1);
 if(carplay_bits(&b,1))for(unsigned i=0;i<4;i++)if(carplay_ue(&b))return -1;
 return b.error?-1:0;
}
struct carplay_nals {const unsigned char *p;size_t size,at;};
static inline size_t carplay_start(const unsigned char *p,size_t n){
 if(n>=4&&!p[0]&&!p[1]&&!p[2]&&p[3]==1)return 4;
 if(n>=3&&!p[0]&&!p[1]&&p[2]==1)return 3;
 return 0;
}
static inline int carplay_nal(struct carplay_nals *it,const unsigned char **p,size_t *n){
 if(it->at==it->size)return 0;
 size_t prefix=carplay_start(it->p+it->at,it->size-it->at);if(!prefix)return -1;
 size_t first=it->at+prefix,end=first;
 while(end<it->size&&!carplay_start(it->p+end,it->size-end))end++;
 it->at=end;while(end>first&&it->p[end-1]==0)end--;
 if(end==first||(it->p[first]&0x80))return -1;
 *p=it->p+first;*n=end-first;return 1;
}
static inline int carplay_h264(const unsigned char *p,size_t n,int config,int *idr){
 struct carplay_nals it={p,n,0};const unsigned char *nal;size_t bytes;int code,sps=0,pps=0,vcl=0;*idr=0;
 while((code=carplay_nal(&it,&nal,&bytes))>0){
  unsigned type=nal[0]&31;
  if(type==7){if(carplay_sps(nal,bytes))return -1;sps=1;}
  else if(type==8){if(bytes<2)return -1;pps=1;}
  else if(!config&&(type==1||type==5)){if(bytes<2)return -1;vcl=1;if(type==5)*idr=1;}
  else if(!config&&(type==6||type==9||type==10||type==11||type==12)){}
  else return -1;
 }
 return code<0||!(config?(sps&&pps):vcl)?-1:0;
}
struct carplay_stream {
 unsigned char header[CARPLAY_HEADER_BYTES];unsigned char *payload;
 size_t header_used,payload_used;unsigned type,size,flags;
 uint64_t generation,highest,active,pts,last_pts;
 int configured,has_idr,has_pts,error;
};
static inline uint64_t carplay_be(const unsigned char *p,unsigned n){uint64_t v=0;while(n--)v=(v<<8)|*p++;return v;}
static inline int carplay_header(struct carplay_stream *s){
 const unsigned char *p=s->header;
 if(memcmp(p,"AIDM",4)||carplay_be(p+4,2)!=1)return -1;
 s->type=(unsigned)carplay_be(p+6,2);s->generation=carplay_be(p+8,8);s->pts=carplay_be(p+16,8);
 s->size=(unsigned)carplay_be(p+24,4);unsigned w=(unsigned)carplay_be(p+28,4),h=(unsigned)carplay_be(p+32,4);
 s->flags=(unsigned)carplay_be(p+36,4);
 if(!s->generation||s->size>CARPLAY_MAX_BYTES)return -1;
 if(s->type==1)return s->size&&s->size<=65536&&w==1280&&h==480&&!s->pts&&!s->flags&&s->generation>s->highest?0:-1;
 if(!s->configured||s->generation!=s->active||w||h)return -1;
 if(s->type==2)return s->size&&s->flags<=1&&(!s->has_pts||s->pts>=s->last_pts)?0:-1;
 return s->type==3&&!s->size&&!s->pts&&!s->flags?0:-1;
}
/* Return 0 for partial input, 1 codec, 2 frame, 3 stop, 4 skipped pre-IDR,
 * or -1. consumed permits multiple records in one read without losing bytes. */
static inline int carplay_feed(struct carplay_stream *s,const unsigned char *p,size_t n,size_t *consumed){
 *consumed=0;if(s->error)return -1;
 if(s->header_used<CARPLAY_HEADER_BYTES){
  size_t take=CARPLAY_HEADER_BYTES-s->header_used;if(take>n)take=n;
  memcpy(s->header+s->header_used,p,take);s->header_used+=take;p+=take;n-=take;*consumed+=take;
  if(s->header_used<CARPLAY_HEADER_BYTES)return 0;
  if(carplay_header(s))return s->error=-1;
 }
 size_t take=s->size-s->payload_used;if(take>n)take=n;
 if(take)memcpy(s->payload+s->payload_used,p,take);
 s->payload_used+=take;*consumed+=take;
 if(s->payload_used<s->size)return 0;
 int result=(int)s->type,idr=0;
 if(s->type!=3&&carplay_h264(s->payload,s->size,s->type==1,&idr))return s->error=-1;
 if(s->type==1){s->highest=s->active=s->generation;s->configured=1;s->has_idr=s->has_pts=0;}
 else if(s->type==2){
  if(s->flags&&!idr)return s->error=-1;
  s->last_pts=s->pts;s->has_pts=1;
  if(idr)s->has_idr=1;else if(!s->has_idr)result=4;
 }else{s->configured=0;s->active=0;}
 s->header_used=s->payload_used=0;return result;
}
#endif
