#include <jni.h>
#include <time.h>
#include <stdlib.h>
#include <string.h>
#include <setjmp.h>
#include "py/compile.h"
#include "py/runtime.h"
#include "py/stackctrl.h"
#include "port/micropython_embed.h"

#if MICROPY_EMIT_NATIVE || MICROPY_EMIT_INLINE_ASM || MICROPY_PERSISTENT_CODE_LOAD || MICROPY_ENABLE_EXTERNAL_IMPORT
#error "Only in-memory Python source is supported"
#endif

// One invocation per isolated process. Never resume the VM after an abort.
static jmp_buf stop;
static unsigned char output[32768];
static size_t used;
static long long deadline;
static unsigned ticks;
static long long now_ms(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (long long)t.tv_sec * 1000 + t.tv_nsec / 1000000;
}
void yaf_tick(void) {
    if ((++ticks & 255) == 0 && now_ms() >= deadline) longjmp(stop,124);
}
void mp_hal_stdout_tx_strn_cooked(const char *s, size_t n) {
    if (n > sizeof(output)-used) longjmp(stop,125);
    memcpy(output+used,s,n);
    used+=n;
}
static int run(const char *source, size_t len, void *heap) {
    volatile int top;
    int aborted=setjmp(stop);
    if(aborted) return aborted;
    deadline=now_ms()+3000;
    mp_embed_init(heap,4<<20,(void *)&top);
    mp_stack_set_limit(160*1024);
    nlr_buf_t nlr;
    if(nlr_push(&nlr)==0) {
        mp_lexer_t *lex=mp_lexer_new_from_str_len(MP_QSTR__lt_stdin_gt_,source,len,0);
        qstr name=lex->source_name;
        mp_parse_tree_t tree=mp_parse(lex,MP_PARSE_FILE_INPUT);
        mp_obj_t fun=mp_compile(&tree,name,false);
        mp_call_function_0(fun);
        nlr_pop();
        return 0;
    }
    mp_obj_print_exception(&mp_plat_print,(mp_obj_t)nlr.ret_val);
    return 1;
}
JNIEXPORT jbyteArray JNICALL Java_local_yaf_studio_Sandbox_python(JNIEnv *env,jclass cls,jbyteArray data) {
    jsize n=(*env)->GetArrayLength(env,data);
    if(n>131072) return NULL;
    char *source=calloc(n+1,1);
    void *heap=malloc(4<<20);
    if(!source || !heap){free(source);free(heap);return NULL;}
    (*env)->GetByteArrayRegion(env,data,0,n,(jbyte*)source);
    used=1;
    output[0]=memchr(source,0,n)?1:run(source,n,heap);
    free(source);
    free(heap);
    jbyteArray result=(*env)->NewByteArray(env,used);
    if(result) (*env)->SetByteArrayRegion(env,result,0,used,(jbyte*)output);
    return result;
}
