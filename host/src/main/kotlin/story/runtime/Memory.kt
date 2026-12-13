package story.runtime

import story.contracts.*
import story.domain.*
import kotlinx.serialization.json.*

fun Engine.initMemory() {
    db.run("CREATE VIRTUAL TABLE IF NOT EXISTS story_search USING fts5(body,content='publication',content_rowid='rowid',tokenize='trigram')")
    db.run("""CREATE TRIGGER IF NOT EXISTS story_search_insert AFTER INSERT ON publication BEGIN
        INSERT INTO story_search(rowid,body) VALUES(new.rowid,new.body); END""")
    db.run("CREATE TABLE IF NOT EXISTS context_manifest(job_id TEXT PRIMARY KEY REFERENCES model_job(id),subject TEXT,boundary INTEGER NOT NULL,policy TEXT NOT NULL,prefix_hash TEXT NOT NULL,input_hash TEXT NOT NULL,bytes INTEGER NOT NULL,evidence TEXT NOT NULL CHECK(json_valid(evidence))) STRICT")
}

/** Every route into an actor prompt goes through the reader's immutable publication grants. */
fun Engine.recall(r:String,p:String,bound:Long,query:String):List<Memory> {
    val recent=history(r,p,5,bound=bound)
    val terms=Regex("[A-Za-z0-9]{3,}|[\\p{IsHan}]{3,}").findAll(query).flatMap { match ->
        val word=match.value.take(24)
        if(word.first().code>127)word.windowed(3,2).asSequence() else sequenceOf(word)
    }.distinct().take(12).toList()
    val retrieved=if(terms.isEmpty())emptyList() else db.rows("""SELECT u.* FROM story_search f JOIN publication u ON u.rowid=f.rowid JOIN reader_grant g ON g.pub_id=u.id
        WHERE story_search MATCH ? AND u.room_id=? AND g.principal_id=? AND u.to_seq<=? AND u.state='PUBLISHED' ORDER BY rank LIMIT 8""",
        terms.joinToString(" OR "){"\""+it+"\""},r,p,bound)
    val opening=db.rows("""SELECT u.* FROM publication u JOIN reader_grant g ON u.id=g.pub_id JOIN game_round t ON t.id=u.round_id WHERE u.room_id=? AND g.principal_id=? AND t.kind='OPENING' AND u.to_seq<=? LIMIT 2""",r,p,bound)
    val summaries=db.rows("SELECT until_seq,body FROM memory_digest WHERE room_id=? AND subject=? AND purpose='RECAP' AND until_seq<=? ORDER BY until_seq DESC LIMIT 4",r,p,bound)
    return ((opening+retrieved+recent).distinctBy { it.s("id") }.map {Memory(it.n("to_seq"),it.s("body"))}+summaries.map {Memory(it.n("until_seq"),it.s("body"))}).sortedBy {it.seq}
}
fun Engine.compact(r:String,p:String,round:Long,bound:Long) {
    if(round<12 || round%12!=0L)return
    val previous=db.one("SELECT max(until_seq) AS seq FROM memory_digest WHERE room_id=? AND subject=? AND purpose='RECAP'",r,p)?.get("seq")?.toLong() ?: 0
    val rows=db.rows("""SELECT u.id,u.body,u.to_seq FROM reader_grant g JOIN publication u ON u.id=g.pub_id WHERE g.principal_id=? AND u.room_id=? AND u.to_seq>? AND u.to_seq<=? AND u.state='PUBLISHED' ORDER BY u.to_seq,u.rowid LIMIT 24""",p,r,previous,bound)
    if(rows.isEmpty())return
    val evidence=rows.map {it.s("id")}
    val body=rows.joinToString("\n"){row->"["+row.s("to_seq")+"] "+row.s("body").split(Regex("(?<=[。！？.!?])")).first().take(96)}
    db.run("INSERT OR IGNORE INTO memory_digest VALUES(?,?,?,'RECAP',?,1,?,?,?)",id(),r,p,bound,hash(evidence.joinToString("/")),json(evidence),body)
}
