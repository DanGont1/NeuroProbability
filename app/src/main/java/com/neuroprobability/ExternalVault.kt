package com.neuroprobability

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.time.Instant

/** Storage Access Framework. No broad storage permissions; no network access. */
object ExternalVault {
    private val handler=Handler(Looper.getMainLooper())
    private const val PREFS="external-vault"
    private const val PREFIX="NP-Snapshot-"
    private var scheduled:Runnable?=null
    private var writing=false
    private var dirty=false
    private fun prefs(c:Context)=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
    fun folder(c:Context):Uri?=prefs(c).getString("tree",null)?.let{Uri.parse(it)}
    fun enabled(c:Context)=prefs(c).getBoolean("enabled",false)
    fun status(c:Context)=prefs(c).getString("status","Niciun director autorizat")?:"—"
    fun lastFile(c:Context)=prefs(c).getString("lastName","—")?:"—"
    fun lastTime(c:Context)=prefs(c).getString("lastTime","—")?:"—"
    fun setFolder(c:Context,uri:Uri,flags:Int){
        require(DocumentsContract.isTreeUri(uri))
        val mask=Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        require(flags and mask==mask){"Directorul trebuie să permită citire și scriere"}
        c.contentResolver.takePersistableUriPermission(uri,flags and mask)
        // Never enable automatic writing until user chooses whether to recover old data.
        prefs(c).edit().putString("tree",uri.toString()).putBoolean("enabled",false).remove("lastHash").remove("lastUri").remove("lastName").remove("lastTime").putString("status","Director autorizat; alege recuperare sau salvare nouă.").apply()
    }
    fun enable(c:Context){require(folder(c)!=null);prefs(c).edit().putBoolean("enabled",true).apply();request(c)}
    fun disable(c:Context){prefs(c).edit().putBoolean("enabled",false).putString("status","Salvare automată oprită").apply()}
    private fun relevant(name:String)=name!=VaultFormat.SETTINGS&&VaultFormat.allowed(name)
    private fun config(c:Context):ByteArray{
        val source=c.getSharedPreferences("updates",Context.MODE_PRIVATE).all
        val obj=JSONObject()
        for((k,v) in source.toSortedMap()) {
            if(k.startsWith("ui-export-")||k.startsWith("success-")||k.startsWith("status-")||k.startsWith("background-")||k.startsWith("history-bg-")||k.startsWith("background-schedule-"))continue
            if(v is String||v is Int||v is Long||v is Boolean||v is Float)obj.put(k,v)
        }
        return obj.toString().toByteArray(Charsets.UTF_8)
    }
    /** Snapshot on main looper after commits, avoiding foreground history writer. */
    fun capture(c:Context):Map<String,ByteArray>{
        val result=linkedMapOf<String,ByteArray>();var total=0L
        for(f in c.filesDir.listFiles().orEmpty().filter{it.isFile&&relevant(it.name)}.sortedBy{it.name}){
            val data=AtomicFile(f).openRead().use{input->require(f.length()<=VaultFormat.MAX_BYTES);val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192);while(true){val n=input.read(buf);if(n<0)break;total+=n;require(total<=VaultFormat.MAX_BYTES);out.write(buf,0,n)};out.toByteArray()};result[f.name]=data
        }
        result[VaultFormat.SETTINGS]=config(c);return result
    }
    fun request(c:Context){val app=c.applicationContext;handler.post{
        if(!enabled(app)||folder(app)==null)return@post
        dirty=true;if(writing)return@post
        scheduled?.let{handler.removeCallbacks(it)}
        val task=Runnable{scheduled=null;flush(app)};scheduled=task;handler.postDelayed(task,1200)
    }}
    private fun flush(c:Context){
        if(!enabled(c)||writing||!dirty)return
        if(SyncStore.historyForegroundBusy){val task=Runnable{scheduled=null;flush(c)};scheduled=task;handler.postDelayed(task,5000);return}
        val tree=folder(c)?:return;dirty=false
        val files=try{capture(c)}catch(e:Exception){prefs(c).edit().putString("status","Captură: ${e.message}").apply();return}
        if(files.keys.none{it!=VaultFormat.SETTINGS}){prefs(c).edit().putString("status","Nu există încă memorie de salvat").apply();return}
        writing=true
        Thread{
            val result=runCatching{
                val hash=VaultFormat.fingerprint(files)
                if(prefs(c).getString("lastHash",null)==hash){
                    val previous=prefs(c).getString("lastUri",null)?.let{Uri.parse(it)}
                    if(previous!=null&&runCatching{c.contentResolver.query(previous,arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),null,null,null)?.use{it.moveToFirst()}==true}.getOrDefault(false))return@runCatching null
                }
                val name=PREFIX+Instant.now().toString().replace(':','-')+"-"+java.util.UUID.randomUUID().toString().take(8)+".zip"
                val parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
                val uri=DocumentsContract.createDocument(c.contentResolver,parent,"application/zip",name)?:error("Crearea fișierului a eșuat")
                try{
                    VaultFormat.write(files,c.contentResolver.openOutputStream(uri,"w")?:error("Scriere indisponibilă"))
                    val checked=VaultFormat.read(c.contentResolver.openInputStream(uri)?:error("Recitire indisponibilă"))
                    require(VaultFormat.fingerprint(checked)==hash){"Verificare după scriere eșuată"}
                    Saved(name,hash,Instant.now().toString(),uri.toString())
                }catch(e:Exception){runCatching{DocumentsContract.deleteDocument(c.contentResolver,uri)};throw e}
            }
            handler.post{
                writing=false
                if(folder(c)==tree){result.onSuccess{if(it!=null)prefs(c).edit().putString("lastName",it.name).putString("lastHash",it.hash).putString("lastTime",it.time).putString("lastUri",it.uri).putString("status","Copie externă verificată").apply().also{if(SyncStore.uiActive)android.widget.Toast.makeText(c,"Memorie externă salvată și verificată",android.widget.Toast.LENGTH_SHORT).show()}}.onFailure{prefs(c).edit().putString("status","Salvare externă eșuată: ${it.message}").apply()}}
                if(dirty)request(c)
            }
        }.start()
    }
    private data class Saved(val name:String,val hash:String,val time:String,val uri:String)
    data class Snapshot(val name:String,val files:Map<String,ByteArray>)
    fun latest(c:Context,tree:Uri):Snapshot?{
        val resolver=c.contentResolver;val children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));val items=mutableListOf<Pair<String,String>>()
        resolver.query(children,arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)?.use{cur->while(cur.moveToNext()){val name=cur.getString(1)?:continue;if(name.startsWith(PREFIX)&&name.endsWith(".zip"))items.add(name to cur.getString(0))}}?:error("Directorul nu poate fi citit")
        for((name,id) in items.sortedByDescending{it.first})try{val uri=DocumentsContract.buildDocumentUriUsingTree(tree,id);return Snapshot(name,VaultFormat.read(resolver.openInputStream(uri)?:error("Fișier indisponibil")))}catch(_:Exception){}
        require(items.isEmpty()){ "Există copii, dar niciuna nu a trecut verificarea. Nu suprascrie directorul." };return null
    }
    /** Explicit restore only. Preserve previous local state and rollback on write failure. */
    fun restore(c:Context,snapshot:Snapshot){
        check(Looper.myLooper()==Looper.getMainLooper());require(!writing&&!SyncStore.historyForegroundBusy&&!SyncStore.hasValidation()){"Oprește activitatea și încearcă din nou"}
        VaultFormat.validate(snapshot.files)
        val settings=JSONObject(snapshot.files.getValue(VaultFormat.SETTINGS).toString(Charsets.UTF_8));require(settings.length()<=1000)
        for(k in settings.keys()){val v=settings.get(k);require(v is String||v is Boolean||v is Int||v is Long||(v is Double&&v.isFinite())){"Setare invalidă: $k"}}
        val before=capture(c);val previous=File(c.filesDir,"before-vault-${System.currentTimeMillis()}.zip")
        // Preserve even a local state that would not pass semantic validation, in a private quarantine ZIP.
        if(before.keys.any{it!=VaultFormat.SETTINGS}){
            SyncStore.write(AtomicFile(previous)){raw->val z=java.util.zip.ZipOutputStream(raw);for((name,bytes) in before){z.putNextEntry(java.util.zip.ZipEntry(name));z.write(bytes);z.closeEntry()};z.finish();z.flush()}
        }
        fun applyFiles(values:Map<String,ByteArray>){
            for(f in c.filesDir.listFiles().orEmpty().filter{relevant(it.name)&&it.name !in values})AtomicFile(f).delete()
            for((name,bytes) in values)if(name!=VaultFormat.SETTINGS)SyncStore.write(AtomicFile(File(c.filesDir,name))){it.write(bytes)}
        }
        fun applySettings(obj:JSONObject){val editor=c.getSharedPreferences("updates",Context.MODE_PRIVATE).edit().clear();for(k in obj.keys()){when(val v=obj.get(k)){is String->editor.putString(k,v);is Boolean->editor.putBoolean(k,v);is Int->editor.putInt(k,v);is Long->editor.putLong(k,v);is Double->editor.putFloat(k,v.toFloat());else->error("Setare incompatibilă")}};require(editor.commit()){ "Salvare setări eșuată" }}
        try{applyFiles(snapshot.files);applySettings(settings)}catch(e:Exception){applyFiles(before);applySettings(JSONObject(before.getValue(VaultFormat.SETTINGS).toString(Charsets.UTF_8)));throw e}
        prefs(c).edit().putString("lastName",snapshot.name).remove("lastHash").remove("lastUri").putString("lastTime",Instant.now().toString()).putString("status","Memorie restaurată din copie verificată").apply()
    }
}
