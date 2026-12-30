#include <jni.h>
#include <time.h>
#include <stdatomic.h>
#include <string.h>
#include "quickjs.h"

static atomic_int cancelled;
typedef struct {
    char text[32768];
    size_t used;
    struct timespec start;
    int status;
} Run;

static int interrupt(JSRuntime *rt, void *ptr) {
    Run *r = ptr;
    struct timespec now;
    clock_gettime(CLOCK_MONOTONIC, &now);
    if (atomic_load(&cancelled)) r->status=130;
    if (now.tv_sec-r->start.tv_sec >= 6) r->status=124;
    return r->status != 0;
}

static void append(Run *r, const char *s, size_t n) {
    if (n > sizeof(r->text)-r->used) {
        r->status=125;
        return;
    }
    memcpy(r->text+r->used,s,n);
    r->used+=n;
}

static JSValue print(JSContext *ctx, JSValueConst self, int argc, JSValueConst *args) {
    Run *r=JS_GetContextOpaque(ctx);
    for(int i=0;i<argc;i++) {
        size_t n;
        const char *s=JS_ToCStringLen(ctx,&n,args[i]);
        if(!s)return JS_EXCEPTION;
        if(i)append(r," ",1);
        append(r,s,n);
        JS_FreeCString(ctx,s);
    }
    append(r,"\n",1);
    return JS_UNDEFINED;
}

JNIEXPORT void JNICALL Java_local_yaf_studio_Sandbox_cancel(JNIEnv *env,jclass cls) {
    atomic_store(&cancelled,1);
}

JNIEXPORT jbyteArray JNICALL Java_local_yaf_studio_Sandbox_evaluate(JNIEnv *env,jclass cls,jbyteArray source) {
    Run r={.used=1};
    atomic_store(&cancelled,0);
    clock_gettime(CLOCK_MONOTONIC,&r.start);
    JSRuntime *rt=JS_NewRuntime();
    if (!rt) return NULL;
    JS_SetMemoryLimit(rt, 24*1024*1024);
    JS_SetMaxStackSize(rt,256*1024);
    JS_SetInterruptHandler(rt,interrupt,&r);
    JSContext *ctx=JS_NewContext(rt);
    if (!ctx) { JS_FreeRuntime(rt);return NULL; }
    JS_SetContextOpaque(ctx,&r);
    JSValue global=JS_GetGlobalObject(ctx);
    JS_SetPropertyStr(ctx,global,"print",JS_NewCFunction(ctx,print,"print",1));
    JS_FreeValue(ctx,global);
    jsize n=(*env)->GetArrayLength(env,source);
    char *buf=js_malloc(ctx,(size_t)n+1);
    if (buf) {
        (*env)->GetByteArrayRegion(env,source,0,n,(jbyte *)buf);
        buf[n]=0;
        JSValue result=JS_Eval(ctx,buf,n,"main.js",JS_EVAL_TYPE_GLOBAL);
        js_free(ctx,buf);
        if(JS_IsException(result)) {
            JSValue err=JS_GetException(ctx);
            append(&r,"stderr: ",8);
            print(ctx,JS_UNDEFINED,1,&err);
            if(!r.status)r.status=1;
            JS_FreeValue(ctx,err);
        }
        JS_FreeValue(ctx,result);
    } else r.status=1;
    JS_FreeContext(ctx);
    JS_FreeRuntime(rt);
    r.text[0]=(char)r.status;
    jbyteArray out=(*env)->NewByteArray(env,r.used);
    if(out)(*env)->SetByteArrayRegion(env,out,0,r.used,(jbyte *)r.text);
    return out;
}
