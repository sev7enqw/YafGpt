"""Run TaskStore's actual table and migration SQL against SQLite."""
from pathlib import Path
import re
import sqlite3

source = Path("src/local/yaf/studio/TaskStore.java").read_text()
ddl = re.findall(r'db.execSQL\("((?:CREATE TABLE task|ALTER TABLE task)[^"]+)"\)', source)
assert len(ddl) == 6
create, summary, steering, work, thread, modelchat = ddl
grant=re.search(r'db.execSQL\("(CREATE TABLE agent_run[^"]+)"',source).group(1)
for version in (1, 2, 3, 4, 5, 6):
    db = sqlite3.connect(":memory:")
    sql = create.replace(", turn_summary TEXT", "")
    if version < 4:
        sql = sql.replace(", thread TEXT NOT NULL DEFAULT '', modelchat INTEGER NOT NULL DEFAULT 0", "")
    if version < 3:
        sql = sql.replace(", work TEXT NOT NULL DEFAULT ''", "")
    if version < 2:
        sql = sql.replace(", steering TEXT NOT NULL DEFAULT ''", "")
    db.execute(sql)
    if version>=5:db.execute(grant)
    db.execute("INSERT INTO task(request,project,scope,source,state,checkpoint) VALUES ('keep','Studio','','','PAUSED','[]')")
    db.execute(summary)
    assert db.execute("SELECT turn_summary FROM task").fetchone()==(None,)
    if version == 1:
        db.execute(steering)
    if version < 3:
        db.execute(work)
    if version < 4:
        db.execute(thread)
        db.execute(modelchat)
    if version<5:db.execute(grant)
    assert db.execute("SELECT count(*) FROM agent_run").fetchone()==(0,)
    assert db.execute("SELECT thread,modelchat FROM task").fetchone()==("",0)
    assert db.execute("SELECT request,checkpoint,steering,work FROM task").fetchone() == ("keep","[]","","")
    db.execute("INSERT INTO task(request,work) VALUES ('second','task-key')")
    assert db.execute("SELECT work FROM task ORDER BY id").fetchall() == [("",),("task-key",)]
    for statement in re.findall(r'db.execSQL\("((?:CREATE TABLE chat_update|CREATE INDEX update_task)[^"]+)"',source):
        db.execute(statement)
    insert = re.search(r'execSQL\("(INSERT INTO chat_update[^"]+)"',source).group(1)
    query = re.search(r'rawQuery\("(SELECT body FROM chat_update[^"]+)"',source).group(1)
    for i in range(10):
        for task in (1,1,2):
            db.execute(insert,(task,str(i),str(i),task))
    assert db.execute(query,(1,)).fetchall()==[(str(i),) for i in range(9,1,-1)]
    assert db.execute("SELECT count(*) FROM chat_update").fetchone()==(20,)
    db.close()
    print(f"PASS SQLite schema v{version} -> v7, previous task and checkpoint intact")
