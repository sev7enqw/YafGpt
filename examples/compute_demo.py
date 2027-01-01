"""Package fixtures after tests/x64.sh and tests/wasm.sh from the repository root."""
from zipfile import ZipFile, ZIP_DEFLATED

with ZipFile("out/YafOS-examples-0.20.0.zip", "w", ZIP_DEFLATED) as z:
    for name in ("hello","upper"):
        z.write("out/x64/"+name, name+".elf")
        z.write("examples/x64/"+name+".s", "source/"+name+".s")
    z.write("out/mul.wasm", "mul.wasm")
    z.write("examples/mul.py", "source/mul.py")
    z.writestr("note.txt", "hello, YafOS! Привет!\n")
    z.writestr("pairs.csv", "".join(f"{i},7\n" for i in range(1024)))
    z.writestr("events.tsv", "OK\t2\nERROR\t5\nERROR\t7\n")
    z.writestr("README.txt", """Примеры YafOS 0.20.0

В локальном проекте импортируйте ZIP. Для распаковки отправьте в чат две строки одним сообщением, заменив путь на ваш.

/unpack inbox/1/YafOS-examples-0.20.0.zip
demo

Далее каждый блок отправьте отдельно. Используйте новое имя результата при повторе.

/yaf run demo/hello.elf

Ожидается Hello from YafOS x86-64!

/compute demo/upper.elf
demo/note.txt
demo/upper.txt

/read demo/upper.txt

Ожидается HELLO, YAFOS! Привет!

/compute demo/mul.wasm
demo/pairs.csv
demo/products.txt

/yaf stream demo/products.txt | wc -l

Ожидается 1024.

/yaf stream demo/products.txt | sum

Ожидается 3666432.

/filter demo/events.tsv
grep ERROR | column 2 | sum
demo/sum.txt

/read demo/sum.txt

Ожидается 12.
""")
