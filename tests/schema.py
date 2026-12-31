"""Run TaskStore's actual table and migration SQL against SQLite."""
from pathlib import Path
import re
import sqlite3

source = Path("src/local/yaf/studio/TaskStore.java").read_text()
ddl = re.findall(r'db.execSQL\("((?:CREATE TABLE task|ALTER TABLE task)[^"]+)"\)', source)
assert len(ddl) == 3
create, steering, work = ddl
for version in (1, 2, 3):
    db = sqlite3.connect(":memory:")
    sql = create
    if version < 3:
        sql = sql.replace(", work TEXT NOT NULL DEFAULT ''", "")
    if version < 2:
        sql = sql.replace(", steering TEXT NOT NULL DEFAULT ''", "")
    db.execute(sql)
    db.execute("INSERT INTO task(request,project,scope,source,state,checkpoint) VALUES ('keep','Studio','','','PAUSED','[]')")
    if version == 1:
        db.execute(steering)
    if version < 3:
        db.execute(work)
    assert db.execute("SELECT request,checkpoint,steering,work FROM task").fetchone() == ("keep","[]","","")
    db.execute("INSERT INTO task(request,work) VALUES ('second','task-key')")
    assert db.execute("SELECT work FROM task ORDER BY id").fetchall() == [("",),("task-key",)]
    db.close()
    print(f"PASS SQLite schema v{version} -> v3, previous task and checkpoint intact")
