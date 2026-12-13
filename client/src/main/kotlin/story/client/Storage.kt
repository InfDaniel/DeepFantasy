package story.client

import story.runtime.Database
import story.runtime.Secrets
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID

/** Called before either database opens. A verified copy becomes active in one preference write. */
fun activeDirectory(default:File,secrets:Secrets):File {
    val current=secrets.get("active-directory")?.let(::File) ?: default
    val pending=secrets.get("pending-directory")?.takeIf {it.isNotBlank()}?.let(::File) ?: return current
    try {
        require(pending.isDirectory)
        if(current.canonicalFile.parentFile==pending.canonicalFile){secrets.put("pending-directory","");return current}
        current.mkdirs()
        RandomAccessFile(File(current,"host.sqlite.lock"),"rw").use {host->
            host.channel.tryLock().use {hostLock->
                requireNotNull(hostLock)
                RandomAccessFile(File(current,"client.sqlite.lock"),"rw").use {client->
                    client.channel.tryLock().use {clientLock->
                        requireNotNull(clientLock)
                        val dir=File(pending,"DeepFantasy-"+UUID.randomUUID())
                        check(dir.mkdir())
                        for(name in listOf("host.sqlite","client.sqlite")){
                            for(suffix in listOf("","-wal")){
                                val src=File(current,name+suffix)
                                if(src.isFile){val copy=src.copyTo(File(dir,name+suffix));require(digest(src)==digest(copy))}
                            }
                            Database(File(dir,name),if(name.startsWith("host"))"host_v1.sql" else "client_v1.sql").use {db->
                                check(db.one("PRAGMA integrity_check")?.values?.first()=="ok")
                                check(db.rows("PRAGMA foreign_key_check").isEmpty())
                            }
                        }
                        secrets.put("active-directory",dir.absolutePath)
                        secrets.put("pending-directory","");secrets.put("storage-error","")
                        return dir
                    }
                }
            }
        }
    }catch(e:Exception){secrets.put("pending-directory","");secrets.put("storage-error",e.javaClass.simpleName);return current}
}
private fun digest(file:File):List<Byte> {
    val d=MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use {stream->val buf=ByteArray(65536);while(true){val n=stream.read(buf);if(n<0)break;d.update(buf,0,n)}}
    return d.digest().toList()
}
