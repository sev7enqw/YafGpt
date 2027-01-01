package local.yaf.studio;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Interpreter for a small Linux AMD64 ET_EXEC profile. Guest virtual addresses
 * are offsets into Java arrays. No native instruction or host syscall dispatch.
 */
final class X64Guest {
    static final int LIMIT=131072, INPUT=32768, OUTPUT=32767, STEPS=1000000;
    private static final int BASE=0x400000, IMAGE=1024*1024, STACK=65536;
    private static final int R=4,W=2,X=1;
    private final byte[] mem=new byte[IMAGE+STACK],perm=new byte[IMAGE+STACK];
    private final long[] reg=new long[16];
    private final ByteArrayOutputStream out=new ByteArrayOutputStream();
    private final byte[] input;
    private int consumed,exit=-1;
    private long pc;
    private boolean zero,sign,carry,overflow;

    static byte[] read(File file)throws IOException{
        long n=file.length();
        if(n<64||n>LIMIT)throw new IOException("ELF size");
        byte[] image=new byte[(int)n];
        try(DataInputStream s=new DataInputStream(new FileInputStream(file))){
            s.readFully(image);
            if(s.read()!=-1)throw new IOException("ELF changed");
        }
        validate(image,null);
        return image;
    }
    private static void require(boolean ok,String message)throws IOException{
        if(!ok)throw new IOException(message);
    }
    // Inspection and the isolated worker use the same loader.
    private static long validate(byte[] file,X64Guest vm)throws IOException{
        require(file.length>=64&&file.length<=LIMIT,"ELF size");
        ByteBuffer b=ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        require(b.getInt(0)==0x464c457f&&b.get(4)==2&&b.get(5)==1&&b.get(6)==1
            &&(b.get(7)==0||b.get(7)==3)&&b.getShort(16)==2&&b.getShort(18)==62
            &&b.getInt(20)==1&&b.getShort(52)==64&&b.getShort(54)==56,"ELF64 static ET_EXEC required");
        long table=b.getLong(32),entry=b.getLong(24);
        int count=b.getShort(56)&65535;
        require(count>0&&count<=32&&table>=64&&table<=file.length-count*56,"ELF program headers");
        long end=BASE;
        boolean executable=false;
        for(int i=0;i<count;i++){
            int h=(int)table+56*i,kind=b.getInt(h),flags=b.getInt(h+4);
            if(kind==0||kind==4||kind==6||kind==0x6474e551&&(flags&X)==0)continue;
            require(kind==1,"Unsupported ELF segment");
            long offset=b.getLong(h+8),address=b.getLong(h+16),size=b.getLong(h+32),length=b.getLong(h+40);
            require(offset>=0&&size>=0&&offset<=file.length&&size<=file.length-offset
                &&length>=size&&address>=end&&address<=BASE+IMAGE&&length<=BASE+IMAGE-address,"ELF segment bounds");
            require(flags==R||flags==(R|X)||flags==(R|W),"ELF permissions");
            end=address+length;
            if((flags&X)!=0&&entry>=address&&entry<address+size)executable=true;
            if(vm!=null){
                int pos=(int)(address-BASE);
                System.arraycopy(file,(int)offset,vm.mem,pos,(int)size);
                Arrays.fill(vm.perm,pos,pos+(int)length,(byte)flags);
            }
        }
        require(executable,"ELF entry point");
        return entry;
    }
    private X64Guest(byte[] image,byte[] stdin)throws IOException{
        require(stdin.length<=INPUT,"stdin limit");
        input=stdin;
        pc=validate(image,this);
        Arrays.fill(perm,IMAGE,mem.length,(byte)(R|W));
        reg[4]=BASE+mem.length-64; // aligned, empty argv, envp and auxv
    }
    private int address(long ptr,int size,int permission)throws IOException{
        require(size>=0&&ptr>=BASE&&ptr<=BASE+mem.length-size,"Guest memory bounds");
        int start=(int)(ptr-BASE);
        for(int i=0;i<size;i++)require((perm[start+i]&permission)!=0,"Guest memory permission");
        return start;
    }
    private long load(long ptr,int width,int permission)throws IOException{
        int pos=address(ptr,width,permission);
        long value=0;
        for(int i=width-1;i>=0;i--)value=(value<<8)|(mem[pos+i]&255);
        return value;
    }
    private void store(long ptr,int width,long value)throws IOException{
        int pos=address(ptr,width,W);
        for(int i=0;i<width;i++){mem[pos+i]=(byte)value;value>>>=8;}
    }
    private long fetch(int width)throws IOException{
        long value=load(pc,width,X);
        pc+=width;
        return value;
    }
    private int next()throws IOException{return (int)fetch(1);}
    private static long mask(int width){return width==8?-1L:(1L<<(8*width))-1;}
    private void writeReg(int id,int width,long value){
        reg[id]=width==1?(reg[id]&~255L)|(value&255):value&mask(width);
    }
    private void push(long x)throws IOException{reg[4]-=8;store(reg[4],8,x);}
    private long pop()throws IOException{long x=load(reg[4],8,R);reg[4]+=8;return x;}
    private boolean condition(int cc)throws IOException{
        switch(cc){
            case 0:return overflow;case 1:return !overflow;
            case 2:return carry;case 3:return !carry;
            case 4:return zero;case 5:return !zero;
            case 6:return carry||zero;case 7:return !carry&&!zero;
            case 8:return sign;case 9:return !sign;
            case 12:return sign!=overflow;case 13:return sign==overflow;
            case 14:return zero||sign!=overflow;case 15:return !zero&&sign==overflow;
            default:throw new IOException("Unsupported branch");
        }
    }
    private long alu(int op,long a,long b,int width)throws IOException{
        long mask=mask(width),msb=1L<<(width*8-1);
        a&=mask;b&=mask;
        long value;
        carry=overflow=false;
        switch(op){
            case 0:
                value=(a+b)&mask;
                carry=Long.compareUnsigned(value,a)<0;
                overflow=(~(a^b)&(a^value)&msb)!=0;break;
            case 1:value=a|b;break;
            case 4:value=a&b;break;
            case 5:case 7:
                value=(a-b)&mask;
                carry=Long.compareUnsigned(a,b)<0;
                overflow=((a^b)&(a^value)&msb)!=0;break;
            case 6:value=a^b;break;
            default:throw new IOException("Unsupported arithmetic");
        }
        zero=value==0;sign=(value&msb)!=0;
        return value;
    }
    private void syscall()throws IOException{
        long op=reg[0],fd=reg[7],ptr=reg[6],length=reg[2];
        reg[1]=pc;
        reg[11]=2|(zero?64:0)|(sign?128:0)|(carry?1:0)|(overflow?2048:0);
        if(op==60||op==231){exit=(int)fd&255;return;}
        if(op==0&&fd==0){
            require(length>=0&&length<=INPUT,"read limit");
            int n=Math.min((int)length,input.length-consumed);
            if(n!=0)System.arraycopy(input,consumed,mem,address(ptr,n,W),n);
            consumed+=n;reg[0]=n;
        }else if(op==1&&fd==1){
            require(length>=0&&length<=OUTPUT-out.size(),"stdout limit");
            if(length!=0)out.write(mem,address(ptr,(int)length,R),(int)length);
            reg[0]=length;
        }else throw new IOException("Unsupported virtual syscall or fd");
    }
    // Only the listed ModR/M forms are accepted. No SIB or high byte registers.
    private void step()throws IOException{
        int op=next(),rex=0;
        if(op>=0x40&&op<=0x4f){rex=op;op=next();}
        int width=(rex&8)!=0?8:4,ext=(rex&1)*8;
        if(op==0x90&&ext==0)return;
        if(op==0xc3){pc=pop();return;}
        if(op==0xe8||op==0xe9||op==0xeb){
            long delta=op==0xeb?(byte)next():(int)fetch(4);
            if(op==0xe8)push(pc);
            pc+=delta;return;
        }
        if(op>=0x50&&op<=0x5f){
            int id=(op&7)+ext;
            if(op<0x58)push(reg[id]);else reg[id]=pop();
            return;
        }
        if(op>=0xb8&&op<=0xbf){writeReg((op&7)+ext,width,fetch(width));return;}
        if(op>=0x70&&op<=0x7f){
            int delta=(byte)next();if(condition(op&15))pc+=delta;return;
        }
        if(op==0x0f){
            int op2=next();
            if(op2==5){syscall();return;}
            if(op2>=0x80&&op2<=0x8f){
                int delta=(int)fetch(4);if(condition(op2&15))pc+=delta;return;
            }
            throw new IOException("Unsupported extended opcode");
        }
        boolean immediate=op==0x80||op==0x81||op==0x83||op==0xc7;
        boolean small=op==0x80||op==0x88||op==0x8a;
        if(small)width=1;
        int m=next(),mode=m>>>6,base=(m&7)+ext,group=(m>>>3)&7,id=group+((rex&4)<<1);
        boolean register=mode==3;
        require(!small||rex!=0||((!register||base<4)&&(immediate||id<4)),"Unsupported high byte register");
        long ptr=0;
        boolean rip=mode==0&&(m&7)==5;
        if(!register){
            require((m&7)!=4,"Unsupported SIB");
            ptr=rip?(int)fetch(4):reg[base];
            if(mode==1)ptr+=(byte)next();
            if(mode==2)ptr+=(int)fetch(4);
        }
        long imm=immediate?(op==0x81||op==0xc7?(int)fetch(4):(byte)next()):0;
        if(rip)ptr+=pc;
        if(op==0x8d){require(!register,"Invalid lea");writeReg(id,width,ptr);return;}
        long value;
        if(op==0x89||op==0x88)value=reg[id];
        else if(op==0xc7){require(group==0,"Unsupported mov");value=imm;}
        else{
            long old=register?reg[base]:load(ptr,width,R);
            if(op==0x8b||op==0x8a){writeReg(id,width,old);return;}
            if(op==0x85){alu(4,old,reg[id],width);return;}
            if(op==0xff&&(group==0||group==1)){
                boolean c=carry;
                value=alu(group==0?0:5,old,1,width);carry=c;
            }else{
                require(immediate||(op<=0x39&&(op&7)==1),"Unsupported x86-64 opcode");
                int kind=immediate?group:op>>>3;
                value=alu(kind,old,immediate?imm:reg[id],width);
                if(kind==7)return;
            }
        }
        if(register)writeReg(base,width,value);else store(ptr,width,value);
    }
    static byte[] execute(byte[] image,byte[] input){
        try{
            X64Guest vm=new X64Guest(image,input);
            for(int i=0;i<STEPS&&vm.exit<0;i++){
                if((i&4095)==0&&Thread.currentThread().isInterrupted())throw new IOException("Interrupted");
                vm.step();
            }
            if(vm.exit<0)return reply(124,"Guest instruction budget exhausted");
            if(vm.exit!=0)return reply(vm.exit,"Guest exit "+vm.exit);
            byte[] data=vm.out.toByteArray();
            String text=new String(data,StandardCharsets.UTF_8);
            require(text.indexOf(0)<0&&Arrays.equals(data,text.getBytes(StandardCharsets.UTF_8)),"Expected UTF-8 output");
            return reply(0,text);
        }catch(IOException ex){return reply(126,ex.getMessage());}
    }
    private static byte[] reply(int status,String text){
        byte[] result=("\0"+text).getBytes(StandardCharsets.UTF_8);
        result[0]=(byte)status;
        return result;
    }
}
