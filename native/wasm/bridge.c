#include <jni.h>
#include <stdio.h>
#include <stdint.h>
#include <string.h>
#include "wasm_export.h"

/* One interpreter per isolated service. No WASI, filesystem, native imports or JIT. */
JNIEXPORT jbyteArray JNICALL Java_local_yaf_studio_Sandbox_wasmRows(JNIEnv *env,jclass cls,jbyteArray input,jintArray args,jint rows){
    static union { uint64_t align; unsigned char data[8*1024*1024]; } pool;
    RuntimeInitArgs init={0};
    init.mem_alloc_type=Alloc_With_Pool;
    init.mem_alloc_option.pool.heap_buf=pool.data;
    init.mem_alloc_option.pool.heap_size=sizeof(pool.data);
    jsize n=(*env)->GetArrayLength(env,input);
    if(n<8||n>131072)return NULL;
    jbyte *buf=(*env)->GetByteArrayElements(env,input,NULL);
    if(!buf)return NULL;
    enum { MAX_ROWS=1024, MAX_ARGS=16 };
    char result[1+MAX_ROWS*12+1]={1};
    char error[128]={0};
    wasm_module_t module=NULL;
    wasm_module_inst_t inst=NULL;
    wasm_exec_env_t exec=NULL;

    uint32_t values[MAX_ARGS]={0};
    wasm_valkind_t params[MAX_ARGS];
    jsize count=args?(*env)->GetArrayLength(env,args):-1;
    wasm_valkind_t type=WASM_I64;
    const char *failure;
    int initialized=0;
    failure="Expected 0..16 i32 arguments";
    if(rows<1||rows>MAX_ROWS||count<0||count%rows||count>rows*MAX_ARGS)goto finish;
    jsize argc=count/rows;
    if(rows>1&&!argc)goto finish;
    failure="WASM initialization failed";
    initialized=wasm_runtime_full_init(&init);
    if(!initialized)goto finish;
    failure="Invalid WebAssembly module";
    if(memcmp(buf,"\0asm\1\0\0\0",8)!=0)goto finish;
    module=wasm_runtime_load((uint8_t*)buf,(uint32_t)n,error,sizeof(error));
    if(!module)goto finish;
    failure="Host imports are disabled";
    if(wasm_runtime_get_import_count(module)!=0)goto finish;
    failure="Cannot instantiate within memory limit";
    inst=wasm_runtime_instantiate(module,65536,0,error,sizeof(error));
    if(!inst)goto finish;
    failure="Expected export run(i32...) -> i32";
    wasm_function_inst_t run=wasm_runtime_lookup_function(inst,"run");
    if(!run||wasm_func_get_result_count(run,inst)!=1)goto finish;
    wasm_func_get_result_types(run,inst,&type);
    if(type!=WASM_I32)goto finish;
    failure="Wrong number of WASM arguments";
    if(wasm_func_get_param_count(run,inst)!=(uint32_t)argc)goto finish;
    if(argc){
        failure="Only i32 WASM arguments are supported";
        wasm_func_get_param_types(run,inst,params);
        for(jsize i=0;i<argc;i++)if(params[i]!=WASM_I32)goto finish;
    }
    failure="WASM execution failed";
    exec=wasm_runtime_create_exec_env(inst,65536);
    if(!exec)goto finish;
    /* Classic WAMR reloads the meter at each top-level call. Split the
       original budget across rows instead of granting a full budget to each. */
    wasm_runtime_set_instruction_count_limit(exec,1000000/rows);
    size_t used=1;
    for(jint row=0;row<rows;row++){
        if(argc){
            (*env)->GetIntArrayRegion(env,args,row*argc,argc,(jint*)values);
            if((*env)->ExceptionCheck(env))goto finish;
        }
        if(!wasm_runtime_call_wasm(exec,run,(uint32_t)argc,values)){
            snprintf(error,sizeof(error),"WASM trap or instruction budget exhausted at row %d",row+1);
            failure=error;
            goto finish;
        }
        int written=snprintf(result+used,sizeof(result)-used,"%s%d",row?"\n":"",(int32_t)values[0]);
        if(written<0||(size_t)written>=sizeof(result)-used)goto finish;
        used+=(size_t)written;
    }
    result[0]=0;
finish:
    if(result[0])snprintf(result+1,sizeof(result)-1,"%s",failure);
    if(exec)wasm_runtime_destroy_exec_env(exec);
    if(inst)wasm_runtime_deinstantiate(inst);
    if(module)wasm_runtime_unload(module);
    if(initialized)wasm_runtime_destroy();
    (*env)->ReleaseByteArrayElements(env,input,buf,JNI_ABORT);
    if((*env)->ExceptionCheck(env))return NULL;
    jsize size=1+(jsize)strlen(result+1);
    jbyteArray reply=(*env)->NewByteArray(env,size);
    if(reply)(*env)->SetByteArrayRegion(env,reply,0,size,(jbyte*)result);
    return reply;
}
