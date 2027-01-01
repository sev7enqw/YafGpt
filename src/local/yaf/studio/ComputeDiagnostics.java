package local.yaf.studio;

import java.io.IOException;
import java.nio.*;
import java.nio.charset.StandardCharsets;

/** Offline self-test. No project files, network or model calls. */
final class ComputeDiagnostics {
    interface Runner {LocalProgram.Result run(ComputeJob job)throws Exception;}
    private static byte[] bytes(String hex){
        byte[] value=new byte[hex.length()/2];
        for(int i=0;i<value.length;i++)value[i]=(byte)Integer.parseInt(hex.substring(i*2,i*2+2),16);
        return value;
    }
    static byte[] echo(){
        // Single RX segment and a writable guest stack. Read into the stack, then write the same bytes.
        byte[] code=bytes("4883ec4031c031ff4889e6ba400000000f0589c2b801000000bf010000000f0531ffb83c0000000f05");
        int size=120+code.length;
        ByteBuffer b=ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        b.put(bytes("7f454c46020101000000000000000000"));
        b.putShort((short)2).putShort((short)62).putInt(1).putLong(0x400078).putLong(64);
        b.position(52);
        b.putShort((short)64).putShort((short)56).putShort((short)1);
        b.position(64);
        b.putInt(1).putInt(5).putLong(0).putLong(0x400000).putLong(0x400000);
        b.putLong(size).putLong(size).putLong(4096).put(code);
        return b.array();
    }
    static String run(Runner runner)throws Exception{
        byte[] mul=bytes("0061736d0100000001070160027f7f017f030201000707010372756e00000a09010700200020016c0b");
        StringBuilder input=new StringBuilder(),expected=new StringBuilder();
        for(int i=0;i<ComputeJob.ROWS;i++){
            input.append(i).append(",7\n");
            if(i!=0)expected.append('\n');
            expected.append(i*7);
        }
        ComputeJob batch=ComputeJob.table(mul,input.toString());
        LocalProgram.Result a=runner.run(batch);
        if(!ComputeJob.verified(batch,a).equals(expected.toString()))throw new IOException("WAMR result mismatch");
        String text="YafOS • Привет, x86-64";
        ComputeJob elf=new ComputeJob(echo(),ComputeJob.ELF,new int[0],1,text.getBytes(StandardCharsets.UTF_8));
        LocalProgram.Result b=runner.run(elf);
        if(!ComputeJob.verified(elf,b).equals(text))throw new IOException("ELF echo mismatch");
        return "WAMR • "+ComputeJob.ROWS+" из "+ComputeJob.ROWS+" верно • "+a.millis+" мс\n"+
            "YafX64 • stdin = stdout • "+b.millis+" мс";
    }
}
