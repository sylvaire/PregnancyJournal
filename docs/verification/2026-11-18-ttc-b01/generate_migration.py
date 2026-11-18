"""Regenerate schema15→16 migration and check unchanged old rows on host SQLite."""
from pathlib import Path
import json
import sqlite3

root=Path(__file__).resolve().parents[3]
schemas=root/'app/schemas/cn.yunji.journal.core.database.JournalDatabase'
old=json.loads((schemas/'15.json').read_text())['database']
new=json.loads((schemas/'16.json').read_text())['database']
before_tables={x['tableName']:x for x in old['entities']}
after_tables={x['tableName']:x for x in new['entities']}
added=[name for name in after_tables if name not in before_tables]
changed=[name for name in after_tables if name in before_tables and after_tables[name]['createSql']!=before_tables[name]['createSql']]
queries=['PRAGMA defer_foreign_keys = ON']
for name in added:
    entity=after_tables[name]
    queries.append(entity['createSql'].replace('${TABLE_NAME}',name))
    queries.extend(i['createSql'].replace('${TABLE_NAME}',name) for i in entity.get('indices',[]))
queries.append("INSERT INTO care_profiles (id,kind) SELECT id,'PREGNANCY' FROM pregnancies")
# Rebuild the full dependent graph into temporary tables first. Replacing one parent
# at a time can leave a deferred-FK counter even when foreign_key_check is clean.
affected=set(changed)
while True:
    dependents={name for name,entity in before_tables.items() if any(f['table'] in affected for f in entity.get('foreignKeys',[]))}
    grown=affected|dependents
    if grown==affected:break
    affected=grown
order=[];pending=set(affected)
while pending:
    ready=[name for name in after_tables if name in pending and not any(f['table'] in pending for f in after_tables[name].get('foreignKeys',[]))]
    if not ready:raise RuntimeError('Migration graph has a cycle')
    for name in ready:order.append(name);pending.remove(name)
for name in order:
    previous=before_tables[name];entity=after_tables[name]
    assert [x['columnName'] for x in previous['fields']]==[x['columnName'] for x in entity['fields']]
    temp='_ttc_'+name
    ddl=entity['createSql'].replace('${TABLE_NAME}',temp)
    for parent in affected:ddl=ddl.replace('REFERENCES `'+parent+'`','REFERENCES `_ttc_'+parent+'`')
    queries.append(ddl)
    columns=','.join('`'+x['columnName']+'`' for x in previous['fields'])
    queries.append(f'INSERT INTO `{temp}` ({columns}) SELECT {columns} FROM `{name}`')
for name in reversed(order):queries.append(f'DROP TABLE `{name}`')
for name in order:
    queries.append(f'ALTER TABLE `_ttc_{name}` RENAME TO `{name}`')
    queries.extend(i['createSql'].replace('${TABLE_NAME}',name) for i in after_tables[name].get('indices',[]))
changed=order

code='''package cn.yunji.journal.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Seed stable ownership before rebuilding shared foreign keys. Existing medical rows remain unchanged. */
object PreconceptionMigration: Migration(15,16) {
    override suspend fun migrate(connection: SQLiteConnection) {
        statements.forEach(connection::execSQL)
        connection.prepare("PRAGMA foreign_key_check").use { check(!it.step()) {"资料关联校验失败，升级未完成"} }
    }
    internal val statements=listOf(
'''+',\n'.join('        """'+query+'"""' for query in queries)+'\n    )\n}\n'
(root/'app/src/main/java/cn/yunji/journal/core/database/PreconceptionMigration.kt').write_text(code,encoding='utf-8')

connection=sqlite3.connect(':memory:')
connection.execute('PRAGMA foreign_keys=ON')
rows={};pending=dict(before_tables)
while pending:
    progressed=False
    for name,entity in list(pending.items()):
        if any(f['table'] not in rows for f in entity.get('foreignKeys',[])):continue
        connection.execute(entity['createSql'].replace('${TABLE_NAME}',name))
        for index in entity.get('indices',[]):connection.execute(index['createSql'].replace('${TABLE_NAME}',name))
        values={f['columnName']:(123 if f['affinity'] in ['INTEGER','REAL'] else name+'_'+f['columnName']) for f in entity['fields']}
        for fk in entity.get('foreignKeys',[]):
            for child,parent in zip(fk['columns'],fk['referencedColumns']):values[child]=rows[fk['table']][parent]
        columns=list(values)
        connection.execute('INSERT INTO `'+name+'` ('+','.join('`'+k+'`' for k in columns)+') VALUES ('+','.join('?' for _ in columns)+')',[values[k] for k in columns])
        rows[name]=values;del pending[name];progressed=True
    if not progressed:raise RuntimeError('Foreign-key cycle '+str(list(pending)))
connection.commit()
before={t:connection.execute('SELECT * FROM `'+t+'`').fetchall() for t in before_tables}
connection.execute('BEGIN')
for query in queries:connection.execute(query)
assert connection.execute('PRAGMA foreign_key_check').fetchall()==[]
connection.commit()
assert before=={t:connection.execute('SELECT * FROM `'+t+'`').fetchall() for t in before_tables}
output=Path(__file__).parent
(output/'migration-statements.json').write_text(json.dumps(queries,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
result=dict(fromSchema=15,toSchema=16,addedTables=added,rebuiltTables=changed,statements=len(queries),oldTablesCompared=len(before_tables),oldRowsUnchanged=True,foreignKeyIssues=0,scope='host SQLite synthetic graph; SQLCipher device validation pending')
(output/'migration-host-check.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(result,ensure_ascii=False))
