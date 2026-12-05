package com.neuroprobability

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.File
import java.time.YearMonth
import java.time.ZoneOffset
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
        private const val INDEX_TAG="np-backup-de-index-v2"
        private const val MAX_PART_JSON=24*1024*1024
        private const val MAX_PART_ZIP=16*1024*1024
        private val partKey=Regex("(?:lotto-meta|euro-meta|keno-meta|lotto-(?:observer|forecast)-[0-9]{4}-[0-9]{2}|euro-[0-9]{4}-[0-9]{2}|keno-(?:[2-9]|10)-[0-9]{4}-[0-9]{2})")
        private const val ALIAS="np-cloud-token-v1"
        private const val MAX_ZIP=32*1024*1024
        private const val MAX_JSON=96*1024*1024
        private val namePattern=Regex("np-de-([0-9]+)-([0-9a-f]{8})-([0-9a-f]{64})\\.json\\.gz")
        private val lock=Any()
    }
    data class Copy(val id:Long,val name:String,val size:Long,val created:String,val incremental:Boolean=false){val time get()=Instant.ofEpochMilli(namePattern.matchEntire(name)!!.groupValues[1].toLong()).toString()}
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
    private fun release(t:String,create:Boolean,tag:String=TAG):Long? {
        val repo=privateRepo(t)
        try{return json("$API/releases/tags/$tag",t).getLong("id")}catch(e:HttpFailure){if(e.code!=404)throw e}
        if(!create)return null
        try{return json("$API/releases",t,"POST",JSONObject().put("tag_name",tag).put("target_commitish",repo.getString("default_branch")).put("name","NeuroProbability DE · $tag").put("body","Backup-uri comprimate. Nu conține tokenul.").put("draft",false).put("prerelease",true).put("make_latest","false")).getLong("id")}catch(e:HttpFailure){if(e.code==422)error("GitHub nu poate crea release-ul. Verifică dacă repository-ul are un README salvat și permite release-uri.");throw e}
    }
    private fun copies(t:String,release:Long):List<Copy>{val out=mutableListOf<Copy>();for(page in 1..100){val a=JSONArray(String(request("$API/releases/$release/assets?per_page=100&page=$page",t),Charsets.UTF_8));for(i in 0 until a.length()){val x=a.getJSONObject(i);val n=x.getString("name");if(namePattern.matches(n)&&x.optString("state")=="uploaded")out.add(Copy(x.getLong("id"),n,x.getLong("size"),x.getString("created_at")))};if(a.length()<100)return out.sortedWith(compareByDescending<Copy>{it.created}.thenByDescending{it.id})};error("Prea multe fișiere în release")}
    fun list():List<Copy> = synchronized(lock){val t=token();val newer=release(t,false,INDEX_TAG)?.let{copies(t,it).map{c->c.copy(incremental=true)}}?:emptyList();val older=release(t,false)?.let{copies(t,it)}?:emptyList();(newer+older).sortedWith(compareByDescending<Copy>{it.created}.thenByDescending{it.id})}
    private fun download(t:String,c:Copy):ByteArray {require(c.size in 1..MAX_ZIP.toLong());val b=request("$API/releases/assets/${c.id}",t,accept="application/octet-stream",max=MAX_ZIP);require(b.size.toLong()==c.size&&digest(b)==namePattern.matchEntire(c.name)!!.groupValues[3]){"Integritatea copiei nu este confirmată"};return b}
    fun restoreText(c:Copy):String=synchronized(lock){val t=token();val r=release(t,false)?:error("Nu există backup-uri");val verified=copies(t,r).firstOrNull{it.id==c.id&&it.name==c.name}?:error("Copia nu mai există");val text=unzip(download(t,verified));val j=JSONObject(text);require(j.getInt("schema")==1&&j.has("ledger")&&j.has("eurojackpot")&&j.has("keno")){"Backup DE incompatibil"};text}
    fun errorText(e:Exception):String=when((e as? HttpFailure)?.code){401->"Token expirat sau invalid";403->"Acces refuzat / limită GitHub";404->"Repository indisponibil sau token fără acces";422->"Cerere GitHub respinsă";else->if(e is HttpFailure)"GitHub HTTP ${e.code}" else if(e is IllegalArgumentException||e is IllegalStateException)e.message?.take(160)?.takeUnless{it.contains("github_pat_")||it.contains("https://") }?:"Operație nereușită" else "Conexiune sau fișier indisponibil"}
    fun automaticSave(store:ResearchStore):String? {if(!automatic())return null;return try{uploadIncremental(store)}catch(e:Exception){("Backup nereușit · "+errorText(e)).also(::status)}catch(_:OutOfMemoryError){"Backup prea mare pentru memoria disponibilă".also(::status)}}
    private data class Asset(val id:Long,val name:String,val size:Long)
    private data class PartRef(val key:String,val fingerprint:String,val records:List<String>,val release:Long,val id:Long,val name:String,val size:Long,val sha:String){
        fun json()=JSONObject().put("key",key).put("fingerprint",fingerprint).put("records",JSONArray(records)).put("release",release).put("id",id).put("name",name).put("size",size).put("sha",sha)
    }
    private fun validHash(s:String)=s.matches(Regex("[0-9a-f]{64}"))
    private fun partName(key:String,sha:String)="np2-$key-$sha.json.gz"
    private fun parseManifest(text:String):List<PartRef>{
        val j=JSONObject(text);require(j.getInt("format")==2&&j.getString("app")=="DE") {"Index backup incompatibil"}
        val a=objects(j.getJSONArray("parts"));require(a.size<=20000){"Prea multe segmente în index"}
        val result=a.map{x->val key=x.getString("key");val fp=x.getString("fingerprint");val sha=x.getString("sha");val records=List(x.getJSONArray("records").length()){x.getJSONArray("records").getString(it)}
            val r=PartRef(key,fp,records,x.getLong("release"),x.getLong("id"),x.getString("name"),x.getLong("size"),sha)
            require(partKey.matches(key)&&validHash(fp)&&validHash(sha)&&r.name==partName(key,sha)&&r.release>0&&r.id>0&&r.size in 1..MAX_PART_ZIP.toLong()&&records.distinct().size==records.size){"Segment index invalid"};r
        };require(result.map{it.key}.distinct().size==result.size&&result.map{it.id}.distinct().size==result.size&&result.map{it.key}.containsAll(listOf("lotto-meta","euro-meta","keno-meta"))){"Index incomplet sau duplicat"};return result
    }
    private fun manifest(refs:List<PartRef>)=JSONObject().put("format",2).put("app","DE").put("parts",JSONArray(refs.sortedBy{it.key}.map{it.json()})).toString()
    private fun assets(t:String,r:Long):MutableList<Asset>{val out=mutableListOf<Asset>();for(page in 1..100){val a=JSONArray(String(request("$API/releases/$r/assets?per_page=100&page=$page",t),Charsets.UTF_8));for(i in 0 until a.length()){val x=a.getJSONObject(i);if(x.optString("state")=="uploaded")out.add(Asset(x.getLong("id"),x.getString("name"),x.getLong("size")))};if(a.length()<100)return out};error("Listă prea mare")}
    private fun send(t:String,r:Long,name:String,bytes:ByteArray):Asset{
        val a=JSONObject(String(request("https://uploads.github.com/repos/$REPO/releases/$r/assets?name=$name",t,"POST",bytes,"application/gzip"),Charsets.UTF_8));require(a.getString("name")==name&&a.getLong("size")==bytes.size.toLong()&&a.getString("state")=="uploaded"){"Upload neconfirmat"};return Asset(a.getLong("id"),name,a.getLong("size"))
    }
    private fun partBytes(t:String,r:PartRef):ByteArray{
        val b=request("$API/releases/assets/${r.id}",t,accept="application/octet-stream",max=MAX_PART_ZIP);require(b.size.toLong()==r.size&&digest(b)==r.sha){"Segment ${r.key} deteriorat"};return b
    }
    private fun partData(r:PartRef,b:ByteArray):JSONObject{
        val raw=String(readBounded(GZIPInputStream(b.inputStream()),MAX_PART_JSON),Charsets.UTF_8);val j=JSONObject(raw);require(j.getInt("format")==2&&j.getString("key")==r.key){"Segment cu identitate greșită"};val d=j.getJSONObject("data")
        val keys=when {
            r.key.endsWith("-meta")->emptyList()
            r.key.startsWith("lotto-forecast-")->objects(d.getJSONArray("forecasts")).map{f->require(f.getString("target").take(7)==r.key.takeLast(7));f.getString("id")}
            r.key.startsWith("lotto-observer-")->d.getJSONObject("records").let{book->book.keys().asSequence().map{k->val row=book.getJSONObject(k);val date=row.getString("round");require(row.getString("game")=="DE"&&k=="DE|$date"&&date.take(7)==r.key.takeLast(7));date}.toList()}
            else->{val rs=objects(d.getJSONArray("rounds"));val ps=objects(d.getJSONArray("plans"));val dates=rs.map{it.getString("date")};require(dates.all{it.take(7)==r.key.takeLast(7)}&&ps.all{it.getString("date") in dates});if(r.key.startsWith("keno-")){val k=r.key.split('-')[1].toInt();require((rs+ps).all{it.getInt("kind")==k}&&ps.map{it.getString("date")}.sorted()==dates.sorted())};dates}
        };require(keys.sorted()==r.records.sorted()){ "Lista înregistrărilor nu corespunde indexului: ${r.key}" };return d
    }
    private fun readIndex(t:String,c:Copy)=parseManifest(unzip(download(t,c)))
    fun uploadIncremental(store:ResearchStore):String=synchronized(lock){
        val t=token();privateRepo(t)
        val indexRelease=release(t,true,INDEX_TAG)!!;val latest=copies(t,indexRelease).firstOrNull()
        if(latest!=null)require(prefs.getString("lastManifest",null)==latest.id.toString()){"Există o copie mai nouă în GitHub. Restaureaz-o înainte de salvare."}
        else if(lastSuccess()=="Niciodată")require(release(t,false)?.let{copies(t,it).isEmpty()}!=false){"Există backup V7.5. Restaurează copia înainte de salvare."}
        val old=latest?.let{readIndex(t,it)}?.associateBy{it.key}?:emptyMap()
        val next=mutableListOf<PartRef>();val seen=mutableSetOf<String>();val releases=mutableMapOf<String,Long>();val listings=mutableMapOf<Long,MutableList<Asset>>();var uploaded=0;var reused=0;var total=0L
        fun listing(r:Long)=listings.getOrPut(r){assets(t,r)}
        store.cloudParts{part->
            require(partKey.matches(part.key)&&seen.add(part.key)&&validHash(part.fingerprint))
            val prev=old[part.key];require(part.records.containsAll(prev?.records?:emptyList())){"Istoric local incomplet: ${part.key}. Restaurează copia externă."}
            if(prev!=null&&prev.fingerprint==part.fingerprint&&prev.records==part.records&&listing(prev.release).any{it.id==prev.id&&it.name==prev.name&&it.size==prev.size}){next.add(prev);reused++;total+=prev.size}
            else {
                val raw=JSONObject().put("format",2).put("key",part.key).put("data",part.load()).toString();require(raw.toByteArray(Charsets.UTF_8).size<=MAX_PART_JSON){"Segment ${part.key} depășește 24 MiB"}
                val b=zip(raw);require(b.size<=MAX_PART_ZIP){"Segment comprimat prea mare"};val sha=digest(b);val name=partName(part.key,sha)
                val month=if(part.key.endsWith("-meta"))YearMonth.now(ZoneOffset.UTC).toString() else part.key.takeLast(7)
                val tag=if(part.key.endsWith("-meta"))"np-de-v2-meta-$month" else "np-de-v2-data-$month"
                val r=releases.getOrPut(tag){release(t,true,tag)!!};val list=listing(r);val oldAsset=list.firstOrNull{it.name==name&&it.size==b.size.toLong()}
                val a=oldAsset?:send(t,r,name,b).also{list.add(it);uploaded++};val ref=PartRef(part.key,part.fingerprint,part.records,r,a.id,name,a.size,sha)
                partData(ref,partBytes(t,ref));next.add(ref);total+=a.size
            }
        }
        require(seen.containsAll(old.keys)){"Istoric local incomplet. Restaurează copia externă."}
        val index=manifest(next);parseManifest(index)
        // If another device published while we were writing, never replace its index.
        require(copies(t,indexRelease).firstOrNull()?.id==latest?.id){"Copia externă s-a modificat; restaurează înainte de salvare"}
        val bytes=zip(index);val sha=digest(bytes);val c=if(latest!=null&&namePattern.matchEntire(latest.name)!!.groupValues[3]==sha)latest else {
            val name="np-de-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(8)}-$sha.json.gz";val a=send(t,indexRelease,name,bytes);Copy(a.id,a.name,a.size,Instant.now().toString(),true)
        }
        download(t,c);check(prefs.edit().putString("lastManifest",c.id.toString()).putString("lastSuccess",Instant.now().toString()).commit())
        // Only obsolete indices are removed. Historical parts and all legacy full backups are retained.
        val warning=runCatching{privateRepo(t);val all=copies(t,indexRelease);require(all.take(5).any{it.id==c.id});for(a in all.drop(5))request("$API/releases/assets/${a.id}",t,"DELETE");""}.getOrElse{" · indici vechi păstrați"}
        "Backup incremental verificat · ${next.size} segmente · $uploaded noi/actualizate · $reused reutilizate · ${total/1024} KiB$warning".also(::status)
    }
    fun restoreCopy(c:Copy,store:ResearchStore):String=synchronized(lock){
        if(!c.incremental){val result=store.restore(restoreText(c));check(prefs.edit().putString("lastSuccess",Instant.now().toString()).commit());return@synchronized result.message}
        val t=token();val release=release(t,false,INDEX_TAG)?:error("Index absent");val verified=copies(t,release).firstOrNull{it.id==c.id&&it.name==c.name}?:error("Copia nu mai există")
        val refs=readIndex(t,verified);val dir=File(app.cacheDir,"np-cloud-restore-${UUID.randomUUID()}");check(dir.mkdirs())
        try{
            // Download and verify every segment before changing local data. Only one segment in RAM.
            for((i,r) in refs.withIndex()){val b=partBytes(t,r);partData(r,b);File(dir,"$i.gz").writeBytes(b)}
            // History first; active bases and pending plans last. Re-running after interruption is safe.
            for(i in refs.indices.sortedBy{if(refs[it].key.endsWith("-meta"))1 else 0}){val r=refs[i];val b=File(dir,"$i.gz").readBytes();require(digest(b)==r.sha);store.cloudImport(r.key,partData(r,b))}
            check(prefs.edit().putString("lastManifest",verified.id.toString()).putString("lastSuccess",Instant.now().toString()).commit());"Restaurare incrementală reușită · ${refs.size} segmente verificate".also(::status)
        }finally{dir.deleteRecursively()}
    }

    fun selfTest():String {
        fun fixture(key:String,data:JSONObject,id:Long,records:List<String> = emptyList()):Pair<PartRef,ByteArray>{
            val raw=JSONObject().put("format",2).put("key",key).put("data",data).toString();val b=zip(raw);val sha=digest(b);val r=PartRef(key,hash(data.toString()),records,1,id,partName(key,sha),b.size.toLong(),sha)
            check(partData(r,b).toString()==data.toString());check(zip(raw).contentEquals(b));return r to b
        }
        val m=listOf("lotto-meta","euro-meta","keno-meta").mapIndexed{i,k->fixture(k,JSONObject().put("test",i),i+1L).first}
        val data=JSONObject().put("rounds",JSONArray(listOf(JSONObject().put("kind",6).put("date","2026-12-01")))).put("plans",JSONArray(listOf(JSONObject().put("kind",6).put("date","2026-12-01"))))
        val (r,b)=fixture("keno-6-2026-12",data,4,listOf("2026-12-01"));val all=m+r
        check(parseManifest(manifest(all)).map{it.json().toString()}==all.sortedBy{it.key}.map{it.json().toString()})
        check(runCatching{parseManifest(manifest(all+r))}.isFailure);check(runCatching{parseManifest(manifest(listOf(r)))}.isFailure)
        check(runCatching{partData(r.copy(key="keno-5-2026-12"),b)}.isFailure);check(runCatching{partData(r.copy(records=emptyList()),b)}.isFailure)
        val damaged=b.copyOf();damaged[damaged.lastIndex]=(damaged.last().toInt() xor 1).toByte();check(digest(damaged)!=r.sha)
        return "TEST LOCAL REUȘIT · GZIP reproductibil · SHA-256 · index complet · duplicate și index incomplet respinse · identitate/înregistrări verificate. Fără GitHub, fără date reale modificate."
    }

}
