.global _start
.section .rodata
msg: .ascii "Hello from YafOS x86-64!\n"
.set size, .-msg
.text
_start:
    mov $1,%eax
    mov $1,%edi
    lea msg(%rip),%rsi
    mov $size,%edx
    syscall
    xor %edi,%edi
    mov $60,%eax
    syscall
