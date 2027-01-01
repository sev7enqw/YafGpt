# Linux x86-64, no libc. Read up to 32767 bytes, uppercase ASCII letters.
.global _start
.bss
buffer: .skip 32767
.text
_start:
    xor %eax,%eax
    xor %edi,%edi
    lea buffer(%rip),%rsi
    mov $32767,%edx
    syscall
    mov %rax,%rdx
    mov %rsi,%r8
    test %eax,%eax
    jz done
    call upper
done:
    mov $1,%eax
    mov $1,%edi
    syscall
    mov $60,%eax
    xor %edi,%edi
    syscall
upper:
    cmpb $97,(%r8)
    jb skip
    cmpb $122,(%r8)
    ja skip
    subb $32,(%r8)
skip:
    inc %r8
    dec %eax
    jnz upper
    ret
