package story.connect

import kotlinx.serialization.json.*
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import story.contracts.*
import story.runtime.*
import java.io.*
import java.net.*
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.*
import javax.net.ssl.*

private fun fingerprint(cert: X509Certificate) = MessageDigest.getInstance("SHA-256").digest(cert.publicKey.encoded).joinToString("") { "%02x".format(it) }
private fun readFrame(socket: Socket): JsonObject {
    val input=DataInputStream(socket.getInputStream());val size=input.readInt()
    checkGame(size in 1..65536)
    val bytes=ByteArray(size);input.readFully(bytes)
    return parse(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()).jsonObject
}
private fun writeFrame(socket: Socket,body: JsonObject) {
    val bytes=body.toString().toByteArray();checkGame(bytes.size<=65536)
    DataOutputStream(socket.getOutputStream()).apply { writeInt(bytes.size);write(bytes);flush() }
}
data class Invitation(val host: String,val port: Int,val pin: String,val token: String) {
    override fun toString() = URI("deepfantasy",null,host,port,"/join",null,pin+"."+token).toASCIIString()
    companion object {
        fun parse(value: String): Invitation {
            val uri=URI(value.trim());val fields=uri.fragment.orEmpty().split(".")
            require(uri.scheme=="deepfantasy" && uri.host!=null && uri.port in 1..65535 && uri.path=="/join" && fields.size==2 && fields[0].matches(Regex("[0-9a-f]{64}")) && fields[1].matches(Regex("[A-Za-z0-9_-]{32,128}")))
            return Invitation(uri.host,uri.port,fields[0],fields[1])
        }
    }
}
class LanHost(private val engine: Engine,address: InetAddress) : Closeable {
    private val certificate: HeldCertificate
    private val server: SSLServerSocket
    private val pool=ThreadPoolExecutor(2,8,30,TimeUnit.SECONDS,ArrayBlockingQueue(16))
    val port get()=server.localPort
    val pin get()=fingerprint(certificate.certificate)
    val hostAddress: String=address.hostAddress
    init {
        val saved=engine.secrets.get("tls-key")
        certificate=if(saved==null) HeldCertificate.Builder().commonName("DeepFantasy").duration(3650,TimeUnit.DAYS).build().also {
            engine.secrets.put("tls-key",it.certificatePem()+it.privateKeyPkcs8Pem())
        } else HeldCertificate.decode(saved)
        val factory=HandshakeCertificates.Builder().heldCertificate(certificate).build().sslContext().serverSocketFactory
        server=factory.createServerSocket(0,16,address) as SSLServerSocket
        Thread({ while(!server.isClosed) {
            try {val socket=server.accept();try {pool.execute {socket.use { runCatching { serve(it) } }}} catch(e: RejectedExecutionException){socket.close()}}
            catch(e: IOException){if(!server.isClosed)close()}
        } },"DeepFantasy-LAN").apply {isDaemon=true;start()}
    }
    fun invite(p: String,r: String): Invitation = engine.db.tx {
        val room=engine.requireRoom(r,p);engine.owner(room,p)
        checkGame(room.s("mode")=="MULTI" && room.s("lifecycle")=="LOBBY")
        val token=engine.token()
        engine.db.run("INSERT INTO invite VALUES(?,?,?,?,?,NULL)",id(),r,hash(token),engine.now()+3600000,room.n("capacity")-1)
        Invitation(hostAddress,port,pin,token)
    }
    private fun serve(socket: Socket) {
        socket.soTimeout=10000
        (socket as SSLSocket).startHandshake()
        var principal: String?=null
        repeat(128) {
            val req=readFrame(socket);val rid=req.str("requestId")
            val reply=try {
                checkGame(req.keys==setOf("v","op","requestId","body") && req.num("v")==1L && rid.length in 1..128)
                val op=req.str("op");val b=req.getValue("body").jsonObject;val def=Contract.op(op)
                checkGame(def.str("scope") in listOf("W","R"),"ACCESS_DENIED")
                Contract.validate(def.str("input"),b)
                val out=when(op) {
                    "link.hello" -> {checkGame(json(1) in b.getValue("versions").jsonArray);obj("version" to 1,"deployment" to pin,"serverTime" to engine.now())}
                    "auth.resume" -> {principal=engine.authenticate(b.str("credential"));obj("principal" to principal,"session" to id())}
                    "invite.preview","auth.join" -> engine.db.tx {
                        val token=b.str("inviteToken")
                        val inv=engine.db.one("SELECT * FROM invite WHERE token_hash=? AND revoked_ms IS NULL AND expires_ms>?",hash(token),engine.now()) ?: throw Rejected("ACCESS_DENIED")
                        val r=inv.s("room_id");val room=engine.db.one("SELECT * FROM room WHERE id=?",r)!!
                        val policy=parse(room.s("policy")).jsonObject
                        if(op=="invite.preview") obj("preview" to engine.world(r)["preview"],"policy" to policy,"room" to r,"inferenceScope" to parse(room.s("inference_scope")),"storyLanguage" to room.s("story_language"))
                        else {
                            val existing=b.opt("credential")?.let(engine::authenticate)
                            val key=hash(token+rid+canonical(b))
                            val saved=engine.secrets.get("join-"+key)
                            if(saved!=null && engine.db.one("SELECT id FROM device_auth WHERE token_hash=? AND revoked_ms IS NULL",hash(parse(saved).jsonObject.str("credential")))!=null) parse(saved).jsonObject
                            else {
                                checkGame(inv.n("remaining")>0 && room.s("lifecycle")=="LOBBY","ROOM_FULL")
                                checkGame(b.num("policyVersion")==policy.num("policyVersion") && b.num("acceptInferenceVersion")==parse(room.s("inference_scope")).jsonObject.num("scopeVersion") && b.str("storyLanguage")==room.s("story_language"))
                                val nick=b.str("nickname");checkGame(nick.isNotBlank() && nick.length<=80)
                                val p=existing ?: id().also {engine.db.run("INSERT INTO principal VALUES(?,?,?)",it,nick,engine.now())}
                                val (member,seat)=engine.bindMember(r,p,b.flag("allowPrivateBackup"))
                                val result=JsonObject(engine.credential(p)+obj("room" to r,"member" to member,"seat" to seat))
                                engine.db.run("UPDATE invite SET remaining=remaining-1 WHERE id=?",inv.s("id"))
                                engine.secrets.put("join-"+key,result.toString());result
                            }
                        }
                    }
                    else -> engine.command(principal ?: throw Rejected("AUTH_REQUIRED"),op,b,rid)
                }
                Contract.validate(def.str("output"),out)
                obj("v" to 1,"requestId" to rid,"ok" to true,"body" to out)
            } catch(e: Exception) {
                val code=(e as? Rejected)?.code ?: "INVALID_INPUT"
                obj("v" to 1,"requestId" to rid,"ok" to false,"error" to obj("code" to code,"retryable" to (code=="MODEL_UNAVAILABLE"),"message" to code))
            }
            writeFrame(socket,reply)
        }
    }
    override fun close() {server.close();pool.shutdownNow()}
    companion object {
        fun addresses(): List<InetAddress> = NetworkInterface.getNetworkInterfaces().toList().filter {it.isUp && !it.isLoopback}.flatMap { it.inetAddresses.toList() }.filter {it is Inet4Address && it.isSiteLocalAddress}
    }
}
class Peer(val invite: Invitation, var credential: String?=null) {
    fun call(op: String,b: JsonObject,request: String=id()): JsonObject {
        val trust=object : X509TrustManager {
            override fun getAcceptedIssuers()=emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain: Array<X509Certificate>,authType: String){throw CertificateException()}
            override fun checkServerTrusted(chain: Array<X509Certificate>,authType: String){
                if(chain.isEmpty() || fingerprint(chain[0])!=invite.pin)throw CertificateException("Host fingerprint changed")
                chain[0].checkValidity()
            }
        }
        val ctx=SSLContext.getInstance("TLS").apply {init(null,arrayOf<TrustManager>(trust),null)}
        (ctx.socketFactory.createSocket() as SSLSocket).use { s ->
            s.soTimeout=8000;s.connect(InetSocketAddress(invite.host,invite.port),5000);s.startHandshake()
            fun send(name: String,body: JsonObject,rid: String): JsonObject {
                writeFrame(s,obj("v" to 1,"requestId" to rid,"op" to name,"body" to body))
                val reply=readFrame(s);checkGame(reply.num("v")==1L && reply.str("requestId")==rid)
                if(!reply.flag("ok"))throw Rejected(reply.getValue("error").jsonObject.str("code"))
                val value=reply.getValue("body").jsonObject;Contract.validate(Contract.op(name).str("output"),value);return value
            }
            if(credential!=null && op !in listOf("auth.join","invite.preview"))send("auth.resume",obj("credential" to credential),id())
            return send(op,b,request)
        }
    }
}
