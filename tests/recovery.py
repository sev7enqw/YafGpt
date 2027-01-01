"""Simulate abrupt process exit with actual TaskStore SQL, not an Android service test."""
import subprocess,sys,sqlite3,tempfile,re,os
from pathlib import Path
src=Path("src/local/yaf/studio/TaskStore.java").read_text()
def sql(prefix):
    return next(s for s in re.findall(r'execSQL\("([^"]+)"',src) if s.startswith(prefix))
if len(sys.argv)>1:
    db=sqlite3.connect(sys.argv[1])
    db.execute(sql("CREATE TABLE task"))
    for i in [1,2]:
        db.execute("INSERT INTO task(id,state,project,scope,source,request,pending) values(?, 'RUNNING','Studio','','','test','write')",(i,))
    db.execute(sql("UPDATE task SET checkpoint=?,pending=NULL"),('[{"type":"function_call_output","call_id":"saved"}]',1))
    db.commit()
    db.execute("UPDATE task SET state='COMPLETED'")
    os._exit(37)
with tempfile.TemporaryDirectory() as d:
    name=d+"/db"
    p=subprocess.run([sys.executable,__file__,name])
    assert p.returncode==37
    db=sqlite3.connect(name)
    db.execute(sql("UPDATE task SET state=CASE WHEN pending"))
    clause=re.search(r'update\("task",v,"(id=\? AND project=\? AND scope=\?[^"]+)"',src).group(1)
    def resume(key,project):
        return db.execute("UPDATE task SET state='QUEUED' WHERE "+clause,(key,project,'')).rowcount
    assert resume(1,"Other")==0 and resume(2,"Studio")==0
    assert resume(1,"Studio")==1 and resume(1,"Studio")==0
    rows=db.execute("select state,checkpoint,pending from task order by id").fetchall()
    assert rows[0][0]=='QUEUED' and 'saved' in rows[0][1] and rows[1]==('REVIEW',None,'write')
    db.close()
    print("PASS abrupt process exit after SQLite commit, rollback of unfinished transaction, scoped resume once, ambiguous write blocked")
src=Path("src/local/yaf/studio/YafIndex.java").read_text()
db=sqlite3.connect(":memory:")
db.execute(sql("CREATE TABLE entry"))
for project in ("A","B","A"):
    db.execute(sql("INSERT OR REPLACE"),(project,"docs/data.txt",4,1,"text/plain"))
assert db.execute("select count(*) from entry").fetchone()==(2,)
print("PASS index schema and project-scoped upsert")
