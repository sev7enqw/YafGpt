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

src=Path("src/local/yaf/studio/TaskStore.java").read_text()
db=sqlite3.connect(":memory:")
db.execute(sql("CREATE TABLE task"))
db.execute(sql("CREATE TABLE agent_run"))
candidate=re.search(r'CANDIDATES="([^"]+)"',src).group(1)
reserve=re.search(r'compileStatement\("(UPDATE agent_run SET used=[^"]+)"',src).group(1)
for i in range(1,13):
    db.execute("INSERT INTO task(id,state,project,scope,model,source,request,checkpoint,modelchat) VALUES(?, 'RUNNING','P','root','M','','goal','[]',1)",(i,))
    db.execute(sql('INSERT INTO agent_run'),(i,'token',1000,10))
for i,condition in enumerate(["pending='write'","state='WAITING'","source='remote'","work='copies'","scope='changed'","model='different'","modelchat=0","checkpoint=NULL","project='other'"],2):
    db.execute("UPDATE task SET "+condition+" WHERE id=?",(i,))
db.execute(sql("UPDATE agent_run SET ready=0"),(11,))
db.execute("UPDATE task SET state='QUEUED' WHERE id=12")
def candidates():
    return sorted(r[0] for r in db.execute(candidate,("P","root","M")))
assert candidates()==[1,12]
assert db.execute(reserve,(2,0,48)).rowcount==0
for i in range(48):
    assert db.execute(reserve,(1,i,48)).rowcount==1
    assert db.execute(reserve,(1,i,48)).rowcount==0
assert db.execute(reserve,(1,48,48)).rowcount==0
db.execute(sql("UPDATE task SET state=CASE WHEN pending"))
db.execute(sql("UPDATE task SET state='QUEUED'"),(12,))
db.execute(sql("UPDATE agent_run SET restarts"),(12,))
db.execute(sql("DELETE FROM agent_run WHERE task NOT IN"))
assert candidates()==[12]
assert db.execute("SELECT task,restarts FROM agent_run").fetchall()==[(12,1)]
assert db.execute("SELECT state FROM task WHERE id=2").fetchone()==("REVIEW",)
assert db.execute("SELECT state FROM task WHERE id=3").fetchone()==("PAUSED",)
print("PASS SQLite auto-resume: only matching project/model/scope, 48 atomic reservations, no pending writes, questions or remote jobs")

# Upgrade a populated v6 database and run the actual continuation query.
db=sqlite3.connect(":memory:")
db.execute(sql("CREATE TABLE task").replace(", turn_summary TEXT",""))
db.execute("INSERT INTO task(request,result,state,modelchat,thread,project,scope,source) VALUES('legacy','answer','ANSWER',1,'T','P','S','')")
db.execute(sql("ALTER TABLE task ADD COLUMN turn_summary"))
past=re.search(r'"(SELECT request,result,turn_summary FROM task [^"]+)"',src).group(1)
for state,thread,project,scope,source,work in [
    ('REVIEW','T','P','S','',''),('FAILED','T','P','S','',''),('ANSWER','other','P','S','',''),
    ('ANSWER','T','P','S','remote',''),('ANSWER','T','P','S','','sandbox'),
    ('COMPLETED','T','other','S','',''),('COMPLETED','T','P','other','','')]:
    key=db.execute("INSERT INTO task(request,state,modelchat,thread,project,scope,source,work) VALUES('new',?,1,?,?,?,?,?)",
                   (state,thread,project,scope,source,work)).lastrowid
    db.execute(sql("UPDATE task SET turn_summary"),("structured",key))
assert db.execute(past,(99,'T','P','S')).fetchall()==[('new','','structured'),('legacy','answer',None)]
print("PASS v6 migration, REVIEW continuity, scope/project/source/work/thread isolation")
