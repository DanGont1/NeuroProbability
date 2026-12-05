package com.neuroprobability

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class CloudBackup(context:Context){
    private val app=context.applicationContext
    private val prefs=app.getSharedPreferences("np-cloud-v1",Context.MODE_PRIVATE)
    companion object {
        const val REPO="DanGont1/NeuroProbability-Backup"
        const val API="https://api.github.com/repos/$REPO"
        private const val TAG="np-backup-de-v1"
        private const val ALIAS="np-cloud-token-v1"
        private const val MAX_ZIP=32*1024*1024
        private const val MAX_JSON=96*1024*1024
        private val namePattern=Regex("np-de-([0-9]+)-([0-9a-f]{8})-([0-9a-f]{64})\\.json\\.gz")
        private val lock=Any()
    }
    data class Copy(val id:Long,val name:String,val size:Long,val created:String){val time get()=Instant.ofEpochMilli(namePattern.matchEntire(name)!!.groupValues[1].toLong()).toString()}
    private class HttpFailure(val code:Int):Exception("GitHub HTTP $code")
    fun configured()=prefs.contains("token")
    fun automatic()=prefs.getBoolean("auto",false)&&configured()
    fun setAutomatic(on:Boolean){require(!on||configured()){"Configurează tokenul"};check(prefs.edit().putBoolean("auto",on).commit())}
    fun status()=prefs.getString("status","Nicio salvare verificată")?:""
    fun lastSuccess()=prefs.getString("lastSuccess","Niciodată")?:""
    fun status(s:String){prefs.edit().putString("status",s).apply()}
    private fun key():SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(ALIAS,null) as? SecretKey)?.let{return it}
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun saveToken(value:String)=synchronized(lock){
        val token=value.trim();require(token.startsWith("github_pat_")&&token.length in 30..512&&token.none{it.isWhitespace()}){"Introdu un token fine-grained GitHub valid"}
        privateRepo(token)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key())
        val enc=cipher.doFinal(token.toByteArray(Charsets.UTF_8));check(prefs.edit().putString("token",Base64.encodeToString(enc,Base64.NO_WRAP)).putString("iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)).putBoolean("auto",false).commit());status("Conectat · backup automat oprit")
    }
    fun disconnect()=synchronized(lock){check(prefs.edit().remove("token").remove("iv").putBoolean("auto",false).commit());status("Deconectat · copiile din GitHub rămân intacte")}
    private fun token():String {
        val e=prefs.getString("token",null)?:error("Configurează tokenul GitHub")
        return try{val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(prefs.getString("iv",null)?:error("IV lipsă"),Base64.NO_WRAP)));String(cipher.doFinal(Base64.decode(e,Base64.NO_WRAP)),Charsets.UTF_8)}catch(_:Exception){error("Token local indisponibil; introdu un token nou")}
    }
    private fun readBounded(input:InputStream,max:Int):ByteArray {val o=ByteArrayOutputStream();val b=ByteArray(8192);input.use{while(true){val n=it.read(b);if(n<0)break;require(o.size().toLong()+n<=max){"Fișier prea mare pentru această versiune"};o.write(b,0,n)}};return o.toByteArray()}
    private fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun zip(text:String):ByteArray {val raw=text.toByteArray(Charsets.UTF_8);require(raw.size<=MAX_JSON){"Backup JSON depășește 96 MiB"};val o=ByteArrayOutputStream();GZIPOutputStream(o).use{it.write(raw)};return o.toByteArray().also{require(it.size<=MAX_ZIP){"Backup comprimat depășește 32 MiB"}}}
    private fun unzip(bytes:ByteArray):String=String(readBounded(GZIPInputStream(bytes.inputStream()),MAX_JSON),Charsets.UTF_8)
    private fun request(url:String,t:String?,method:String="GET",body:ByteArray?=null,content:String="application/json",accept:String="application/vnd.github+json",max:Int=2*1024*1024,redirects:Int=0):ByteArray {
        val u=URL(url);require(u.protocol=="https"&&u.userInfo==null&&u.port in listOf(-1,443)){"Adresă GitHub nevalidă"}
        val trusted=u.host in listOf("api.github.com","uploads.github.com")
        require(trusted||(method=="GET"&&t==null&&u.host.endsWith(".githubusercontent.com"))){"Destinație nepermisă"}
        val c=(u.openConnection() as HttpURLConnection).apply{instanceFollowRedirects=false;connectTimeout=15000;readTimeout=60000;requestMethod=method;setRequestProperty("Accept",accept);setRequestProperty("User-Agent","NeuroProbability-Cloud/1");if(trusted){setRequestProperty("X-GitHub-Api-Version","2022-11-28");if(t!=null)setRequestProperty("Authorization","Bearer $t")};if(body!=null){doOutput=true;setRequestProperty("Content-Type",content);setFixedLengthStreamingMode(body.size)}}
        try{if(body!=null)c.outputStream.use{it.write(body)};val code=c.responseCode
            if(code in listOf(301,302,303,307,308)){require(method=="GET"&&redirects<4){"Redirecționare neașteptată"};val dest=URL(u,c.getHeaderField("Location")?:error("Redirecționare fără adresă"));require(dest.protocol=="https"&&dest.host.endsWith(".githubusercontent.com")){"Redirecționare nepermisă"};return request(dest.toString(),null,accept=accept,max=max,redirects=redirects+1)}
            if(code !in 200..299)throw HttpFailure(code)
            if(code==204)return ByteArray(0)
            return readBounded(c.inputStream,max)
        }finally{c.disconnect()}
    }
    private fun json(url:String,t:String,method:String="GET",body:JSONObject?=null)=JSONObject(String(request(url,t,method,body?.toString()?.toByteArray(Charsets.UTF_8)),Charsets.UTF_8))
    private fun privateRepo(t:String):JSONObject {val r=json(API,t);require(r.getBoolean("private")&&r.getString("full_name").equals(REPO,true)){"Backup oprit: repository-ul nu este privat sau nu este cel configurat"};return r}
    private fun release(t:String,create:Boolean):Long? {
        val repo=privateRepo(t)
        try{return json("$API/releases/tags/$TAG",t).getLong("id")}catch(e:HttpFailure){if(e.code!=404)throw e}
        if(!create)return null
        try{return json("$API/releases",t,"POST",JSONObject().put("tag_name",TAG).put("target_commitish",repo.getString("default_branch")).put("name","NeuroProbability DE · copii de siguranță").put("body","Backup-uri comprimate. Nu conține tokenul.").put("draft",false).put("prerelease",true).put("make_latest","false")).getLong("id")}catch(e:HttpFailure){if(e.code==422)error("GitHub nu poate crea release-ul. Verifică dacă repository-ul are un README salvat și permite release-uri.");throw e}
    }
    private fun copies(t:String,release:Long):List<Copy>{val out=mutableListOf<Copy>();for(page in 1..100){val a=JSONArray(String(request("$API/releases/$release/assets?per_page=100&page=$page",t),Charsets.UTF_8));for(i in 0 until a.length()){val x=a.getJSONObject(i);val n=x.getString("name");if(namePattern.matches(n)&&x.optString("state")=="uploaded")out.add(Copy(x.getLong("id"),n,x.getLong("size"),x.getString("created_at")))};if(a.length()<100)return out.sortedWith(compareByDescending<Copy>{it.created}.thenByDescending{it.id})};error("Prea multe fișiere în release")}
    fun list():List<Copy> = synchronized(lock){val t=token();val r=release(t,false)?:return@synchronized emptyList();copies(t,r)}
    private fun download(t:String,c:Copy):ByteArray {require(c.size in 1..MAX_ZIP.toLong());val b=request("$API/releases/assets/${c.id}",t,accept="application/octet-stream",max=MAX_ZIP);require(b.size.toLong()==c.size&&digest(b)==namePattern.matchEntire(c.name)!!.groupValues[3]){"Integritatea copiei nu este confirmată"};return b}
    fun restoreText(c:Copy):String=synchronized(lock){val t=token();val r=release(t,false)?:error("Nu există backup-uri");val verified=copies(t,r).firstOrNull{it.id==c.id&&it.name==c.name}?:error("Copia nu mai există");val text=unzip(download(t,verified));val j=JSONObject(text);require(j.getInt("schema")==1&&j.has("ledger")&&j.has("eurojackpot")&&j.has("keno")){"Backup DE incompatibil"};text}
    fun upload(text:String):String=synchronized(lock){
        val t=token();val bytes=zip(text);val sha=digest(bytes);val r=release(t,true)!!
        val newest=copies(t,r).firstOrNull()
        if(newest!=null&&namePattern.matchEntire(newest.name)!!.groupValues[3]==sha){
            download(t,newest);check(prefs.edit().putString("lastSuccess",Instant.now().toString()).commit())
            return@synchronized "Date neschimbate · copia externă verificată SHA-256".also(::status)
        }
        val name="np-de-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(8)}-$sha.json.gz"
        // Never overwrite an existing backup; verify the new asset by downloading it.
        val a=JSONObject(String(request("https://uploads.github.com/repos/$REPO/releases/$r/assets?name=$name",t,"POST",bytes,"application/gzip"),Charsets.UTF_8));require(a.getString("name")==name&&a.getLong("size")==bytes.size.toLong()&&a.getString("state")=="uploaded") {"Upload neconfirmat"}
        val c=Copy(a.getLong("id"),name,a.getLong("size"),a.getString("created_at"));download(t,c)
        check(prefs.edit().putString("lastSuccess",Instant.now().toString()).commit())
        val warning=runCatching{privateRepo(t);val all=copies(t,r);require(all.take(5).any{it.id==c.id});for(old in all.drop(5))request("$API/releases/assets/${old.id}",t,"DELETE");""}.getOrElse{" · curățarea copiilor vechi nu a reușit"}
        val result="Backup verificat SHA-256 · ${bytes.size/1024} KiB$warning";status(result);result
    }
    fun errorText(e:Exception):String=when((e as? HttpFailure)?.code){401->"Token expirat sau invalid";403->"Acces refuzat / limită GitHub";404->"Repository indisponibil sau token fără acces";422->"Cerere GitHub respinsă";else->if(e is HttpFailure)"GitHub HTTP ${e.code}" else if(e is IllegalArgumentException||e is IllegalStateException)e.message?.take(160)?.takeUnless{it.contains("github_pat_")||it.contains("https://") }?:"Operație nereușită" else "Conexiune sau fișier indisponibil"}
    fun automaticSave(export:()->String):String? {if(!automatic())return null;return try{upload(export())}catch(e:Exception){("Backup nereușit · "+errorText(e)).also(::status)}catch(_:OutOfMemoryError){"Backup prea mare pentru memoria disponibilă".also(::status)}}
}
