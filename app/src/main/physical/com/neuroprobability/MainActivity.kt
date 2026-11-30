package com.neuroprobability

import android.app.Activity
import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.*
import java.io.File
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import kotlin.math.*

class MainActivity:Activity() {
    private val worker=Executors.newSingleThreadExecutor()
    @Volatile private var canceled=false
    @Volatile private var busy=false
    private lateinit var root:LinearLayout
    private lateinit var base:List<OrderedDraw>
    private lateinit var archive:List<OrderedDraw>
    private var scenario=Scenario.IDENTICAL
    private var config=PhysicalConfig()
    private var seed=2026L
    private var profileSeed=2023L
    private var runs=2
    private var result:SimResult?=null
    private var batch:BatchReport?=null
    private var ball:Int?=null
    private var pending:ByteArray?=null
    private var page="home"
    private val store get()=File(filesDir,"physical-v5")
    private val archiveFile get()=File(store,"ordered.csv")
    private val bg=Color.rgb(16,23,31)
    private val fg=Color.rgb(226,233,240)
    private val muted=Color.rgb(151,180,197)
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);window.statusBarColor=bg;window.navigationBarColor=bg
        try {
            base=OrderedArchive.parse(assets.open("modern_ordered.csv").bufferedReader().use{it.readText()});require(base.size==404 && base.first().date.toString()=="2023-01-18" && base.last().date.toString()=="2026-11-28")
            migrate();archive=if(archiveFile.exists())OrderedArchive.merge(base,OrderedArchive.parse(archiveFile.readText()))else base
            home()
        }catch(e:Exception){screen("Eroare de inițializare","home");label(e.message?:"Arhivă invalidă")}
    }
    private fun migrate(){
        val marker=getSharedPreferences("physical-v5-migration",MODE_PRIVATE)
        if(marker.getBoolean("clean",false))return
        (getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler).cancelAll()
        // Only private legacy data; shared user exports outside the app are untouched.
        for(f in filesDir.listFiles().orEmpty())require(f.deleteRecursively()){ "Nu am putut șterge datele vechi: ${f.name}" }
        for(n in databaseList())require(deleteDatabase(n)){"Nu am putut șterge baza veche: $n"}
        val prefs=File(applicationInfo.dataDir,"shared_prefs").listFiles().orEmpty()
        for(f in prefs){if(f.name.endsWith(".xml")&&f.name!="physical-v5-migration.xml")deleteSharedPreferences(f.name.removeSuffix(".xml"))}
        require(store.mkdirs()||store.isDirectory);require(marker.edit().putBoolean("clean",true).commit())
    }
    private fun screen(title:String,which:String){page=which;val scroll=ScrollView(this).apply{setBackgroundColor(bg);isFillViewport=true};root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,22,24,32)};scroll.addView(root);setContentView(scroll)
        scroll.setOnApplyWindowInsetsListener{v,i->val b=if(android.os.Build.VERSION.SDK_INT>=30)i.getInsets(android.view.WindowInsets.Type.systemBars())else null;v.setPadding(b?.left?:i.systemWindowInsetLeft,b?.top?:i.systemWindowInsetTop,b?.right?:i.systemWindowInsetRight,b?.bottom?:i.systemWindowInsetBottom);i}
        label(title,24);if(which!="home")button("‹ Meniu principal"){home()}
    }
    private fun label(s:String,size:Int=15):TextView=TextView(this).apply{text=s;textSize=size.toFloat();setTextColor(if(size<14)muted else fg);setPadding(0,8,0,8);root.addView(this)}
    private fun button(s:String,action:()->Unit)=Button(this).apply{text=s;isAllCaps=false;setTextColor(fg);setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(42,65,81)));root.addView(this,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=8});setOnClickListener{try{action()}catch(e:Exception){toast(e.message?:"Eroare")}}}
    private fun field(s:String,v:String):EditText{label(s,13);return EditText(this).apply{setText(v);setTextColor(fg);setSingleLine(true);root.addView(this)}}
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    private fun home(){if(busy)return;screen("NeuroProbability · V5.2","home");label("PHYSICAL & ACOUSTIC RESEARCH",13);label("${archive.size} extrageri reale · ${archive.first().date} — ${archive.last().date}\nOrdinea originală a bilelor. Superzahl separat.\nModel fizic ipotetic, fără predicții.");button("START · simulare 3D numerică"){simulation()};button("REAL DATA · arhivă și poziții"){real()};button("49 BALLS · profiluri fizice"){profiles()};button("PHYSICS · configurare"){settings()};button("ACOUSTICS · spectru / WAV"){acoustics()};button("LABORATORY · comparație scenarii"){lab()};button("EXPORT · rapoarte"){exports()}}
    private fun real(){screen("REAL DATA","real");label("CSV local din sursa furnizată. Nicio extragere înainte de 18.01.2023. Numerele nu sunt sortate.");button("Import CSV / ZIP WestLotto"){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*"},101)};button("Export CSV ordonat"){save("NeuroProbability-modern-ordered.csv","text/csv",OrderedArchive.csv(archive).toByteArray())};val p=OrderedArchive.positions(archive);for(w in listOf(10,25,50,100,200)){if(archive.size>=w){val recent=OrderedArchive.positions(archive.takeLast(w));val top=(1..49).sortedWith(compareByDescending<Int>{recent[it-1].sum()}.thenBy{it}).take(6);label("Top descriptiv $w: "+top.joinToString{ "$it(${recent[it-1].sum()})" },13)}};label("Număr | P1 P2 P3 P4 P5 P6 | Total\n"+(1..49).joinToString("\n"){n->"%02d | %s | %d".format(n,p[n-1].joinToString(" "){"%02d".format(it)},p[n-1].sum())},14);label("Extrageri – cele mai noi primele (ordinea internă este păstrată)");label(archive.asReversed().joinToString("\n"){"${it.date}  ${it.balls.joinToString(" · ")}  SZ ${it.superzahl}"},13)}
    private fun settings(){screen("PHYSICS","settings");label("Tambur sferic virtual Ø 780 mm; 49 bile Ø 54 mm / 25 g. Patru agitatoare și un canal de captare sunt aproximații, nu geometrie verificată.");val rpm=field("Rotație ipotetică (10–60 rpm)",config.rpm.toString());val mix=field("Amestecare inițială (1–10 s)",config.mixingSeconds.toString());val duration=field("Limită simulare (10–180 s)",config.maxSeconds.toString());val gate=field("Raza deschiderii virtuale (0.040–0.095 m)",config.gateRadius.toString());val dt=field("Pas numeric (0.000625–0.0025 s)",config.dt.toString());val sd=field("Seed condiții inițiale (reproductibilitate)",seed.toString());val ps=field("Seed profiluri fizice ipotetice",profileSeed.toString());button("Aplică") {config=PhysicalConfig(rpm.text.toString().toDouble(),mix.text.toString().toDouble(),duration.text.toString().toDouble(),dt=dt.text.toString().toDouble(),gateRadius=gate.text.toString().toDouble());seed=sd.text.toString().toLong();profileSeed=ps.text.toString().toLong();home()}}
    private fun chooseScenario(){val sp=Spinner(this);sp.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,Scenario.values().map{it.name});sp.setSelection(scenario.ordinal);sp.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener{override fun onNothingSelected(parent:AdapterView<*>?){};override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long){scenario=Scenario.values()[position]}};root.addView(sp)}
    private fun simulation(){screen("START · simulare","sim");label("Traiectorii 3D calculate numeric, fără randare grafică. Captarea nu este forțată: o rundă poate rămâne incompletă.");chooseScenario();label("${config.rpm} rpm · seed $seed · profil $profileSeed");button("Pornește simularea") {val s=scenario;val c=config;val sd=seed;val ps=profileSeed;task("Simulare",{PhysicalEngine.simulate(s,sd,c,ps,cancel={canceled})}){r->result=r;simulation()}}
        result?.let{r->label("Ultima simulare: ${r.scenario} · seed ${r.seed}\n${r.order.joinToString(" → ")}\n${if(r.completed)"6 bile captate"else "Rundă incompletă"} · ${r.elapsed} s\nImpulsuri de contact: ${r.collisions}\nPenetrare brută maximă: ${r.maxPenetration*1000} mm\nReziduu după solver: ${r.residualPenetration*1000} mm\nPași cu reziduu >1 mm: ${r.residualViolations}\nIntrări canal: ${r.admissions}\nReziduu bilanț energetic: ${r.audit?.residual} J\nEvenimente audio păstrate: ${r.impacts.size}/${r.audioEligible}");button("Acustică"){acoustics()};button("Export raport simulare"){exportSimulation(r)}}}
    private fun profiles(){screen("49 BALLS","profiles");label("Profiluri ipotetice, NU măsurători ale bilelor reale. Material nominal: poliuretan.");chooseScenario();button("Afișează profilurile selectate"){val p=PhysicalEngine.profiles(scenario,profileSeed);val real=OrderedArchive.positions(archive);label(p.joinToString("\n\n"){"Bila ${it.id} · ${"%.3f".format(it.mass*1000)} g · Ø ${"%.3f".format(it.radius*2000)} mm\nE ${"%.2f".format(it.elasticPa/1e6)} MPa · frecare ${"%.3f".format(it.friction)}\nRezonanță model ${"%.1f".format(it.resonance)} Hz · real P1–P6 ${real[it.id-1].joinToString("/")}"},14)}}
    private fun acoustics(){screen("ACOUSTICS","audio");val r=result;if(r==null){label("Rulează întâi o simulare START.");return};label("Semnale sintetice rezultate din impulsuri, nu înregistrări ale aparatului. Întreaga durată simulată; maximum 1000 evenimente eligibile cu energie maximă pe secundă (nu înregistrare integrală). 3 moduri și ecouri ipotetice. WAV mono 24 kHz, amplitudine normalizată. Distribuție modală aproximativă și FFT a WAV sintetizat, nu a unui aparat real. dB relativi, nu nivel de presiune sonoră.");val f=field("Filtru bilă (0 = toate)",(ball?:0).toString());button("Afișează distribuția modală"){val n=f.text.toString().toInt();require(n in 0..49);ball=n.takeIf{it>0};label(AcousticEngine.spectrum(r,ball).joinToString("\n"){"${it.first} Hz  · energie ponderată ${"%.5f".format(it.second)}"}.ifBlank{"Niciun eveniment în fereastra audio"})};button("FFT · vârfuri WAV sintetizat"){val n=f.text.toString().toInt();require(n in 0..49);task("FFT",{AcousticEngine.fftSpectrum(r,n.takeIf{it>0})}){sp->acoustics();label(sp.filterIndexed{i,v->i>0&&i<sp.lastIndex&&v.second>sp[i-1].second&&v.second>=sp[i+1].second}.sortedByDescending{it.second}.take(15).joinToString("\n"){"%.1f Hz · %.1f dB rel.".format(it.first,it.second)}.ifBlank{"Niciun vârf"});button("Export spectru CSV"){save("NP-fft-${r.seed}-ball-$n.csv","text/csv",("frequency_hz,relative_db\n"+sp.joinToString("\n"){"${it.first},${it.second}"}).toByteArray())}}};button("Generează / exportă WAV"){val n=f.text.toString().toInt();require(n in 0..49);val b=n.takeIf{it>0};task("Sinteză WAV",{AcousticEngine.wave(r,ball=b)}){bytes->acoustics();save("NP-sim-${r.seed}-ball-$n.wav","audio/wav",bytes)}}}
    private fun lab(){screen("LABORATORY","lab");button("AUDIT PAS TEMPORAL · IDENTICAL") {val c=config;val sd=seed;val ps=profileSeed;task("Audit numeric",{listOf(.0025,.00125,.000625).map{dt->PhysicalEngine.simulate(Scenario.IDENTICAL,sd,c.copy(dt=dt),ps,recordAudio=false,cancel={canceled})}}){rr->lab();label("Comparație descriptivă, traiectoriile sunt haotice; nu se cere aceeași ordine.\n"+rr.joinToString("\n"){"dt=${it.config.dt}: ${it.order.size}/6, reziduu ${it.residualPenetration*1000} mm, bilanț ${it.audit?.residual} J"});button("Export audit JSON"){save("NP-v5.2-dt-audit.json","application/json",rr.joinToString(",",prefix="[",postfix="]"){ResearchLab.simulationJson(it)}.toByteArray())}}};label("Comparație descriptivă: IDENTICAL, MASS, DIAMETER, ELASTICITY, FRICTION, COMBINED. Aceleași condiții inițiale pe scenarii. Niciun rezultat real nu intră în motorul fizic.");val f=field("Runde / scenariu (1–100)",runs.toString());button("START LAB") {val n=f.text.toString().toInt();require(n in 1..100);runs=n;val a=archive.toList();val c=config;val sd=seed;val ps=profileSeed;task("Laborator",{ResearchLab.run(a,n,sd,c,ps,cancel={canceled},progress={i,total->runOnUiThread{progressLabel?.text="$i / $total runde"}})}){r->batch=r;lab()}};batch?.let{r->label(ResearchLab.summary(r));button("Export ZIP laborator"){task("Export laborator",{zip("laboratory.json" to ResearchLab.json(r).toByteArray(),"real_ordered.csv" to OrderedArchive.csv(r.actual).toByteArray())}){b->lab();save("NeuroProbability-v5.2-laboratory.zip","application/zip",b)}}}}
    private fun exports(){screen("EXPORT","export");button("CSV real"){save("NeuroProbability-modern-ordered.csv","text/csv",OrderedArchive.csv(archive).toByteArray())};result?.let{r->button("Ultima simulare JSON ZIP"){exportSimulation(r)}};batch?.let{r->button("Ultimul laborator JSON ZIP"){task("Export laborator",{zip("laboratory.json" to ResearchLab.json(r).toByteArray(),"real_ordered.csv" to OrderedArchive.csv(r.actual).toByteArray())}){b->exports();save("NeuroProbability-v5.2-laboratory.zip","application/zip",b)}}};label("Rapoartele ultimei sesiuni sunt în memorie până la închiderea aplicației. Exportă-le înainte de a ieși.")}
    private fun exportSimulation(r:SimResult){task("Export simulare",{zip("simulation.json" to ResearchLab.simulationJson(r).toByteArray(),"trajectories.csv" to ResearchLab.trackCsv(r).toByteArray(),"synthetic.wav" to AcousticEngine.wave(r))}){b->exports();save("NeuroProbability-v5.2-simulation.zip","application/zip",b)}}
    private fun zip(vararg files:Pair<String,ByteArray>):ByteArray{val o=java.io.ByteArrayOutputStream();ZipOutputStream(o).use{z->for((name,bytes)in files){z.putNextEntry(ZipEntry(name));z.write(bytes);z.closeEntry()}};return o.toByteArray()}
    private var progressLabel:TextView?=null
    private fun <T> task(title:String,work:()->T,done:(T)->Unit){if(busy)return;busy=true;canceled=false;screen(title,"running");progressLabel=label("Calcul în curs…");button("STOP") {canceled=true;progressLabel?.text="Oprire…"};worker.execute{try{val r=work();runOnUiThread{if(!isDestroyed){busy=false;progressLabel=null;if(canceled)home()else done(r)}}}catch(e:Exception){runOnUiThread{if(!isDestroyed){busy=false;progressLabel=null;home();toast(e.message?:"Calcul oprit")}}}}}
    private fun save(name:String,mime:String,bytes:ByteArray){pending=bytes;startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type=mime;putExtra(Intent.EXTRA_TITLE,name)},102)}
    private fun readLimited(stream:java.io.InputStream):ByteArray{val o=java.io.ByteArrayOutputStream();val b=ByteArray(8192);while(true){val n=stream.read(b);if(n<0)break;o.write(b,0,n);require(o.size()<=8_000_000){"Fișier prea mare"}};return o.toByteArray()}
    private fun importBytes(bytes:ByteArray):List<OrderedDraw>{var raw=bytes;if(bytes.size>=2&&bytes[0]==80.toByte()&&bytes[1]==75.toByte()){ZipInputStream(bytes.inputStream()).use{z->var found:ByteArray?=null;while(true){val e=z.nextEntry?:break;if(!e.isDirectory&&e.name.endsWith(".csv",true)){require(found==null){"ZIP cu mai multe CSV"};found=readLimited(z)};z.closeEntry()};raw=requireNotNull(found){"ZIP fără CSV"}}};val text=raw.toString(Charsets.UTF_8);return OrderedArchive.parse(if(text.contains('\uFFFD'))raw.toString(Charsets.ISO_8859_1)else text)}
    @Deprecated("Legacy activity result used for compatibility") override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){super.onActivityResult(requestCode,resultCode,data);if(resultCode!=RESULT_OK){if(requestCode==102)pending=null;return};val uri=data?.data?:return;try{if(requestCode==101){val bytes=contentResolver.openInputStream(uri)!!.use{readLimited(it)};val rows=importBytes(bytes);val merged=OrderedArchive.merge(archive,rows);val tmp=File(store,"ordered.tmp");tmp.writeText(OrderedArchive.csv(merged));require(tmp.renameTo(archiveFile)){"Salvare eșuată"};val added=merged.size-archive.size;archive=merged;real();toast("$added extrageri noi; ordinea păstrată")};if(requestCode==102){val b=pending?:return;contentResolver.openOutputStream(uri,"w")!!.use{it.write(b)};pending=null;toast("Export salvat")}}catch(e:Exception){pending=null;toast(e.message?:"Import/export eșuat")}}
    @Deprecated("Legacy navigation") override fun onBackPressed(){if(busy){canceled=true;return};if(page=="home")super.onBackPressed()else home()}
    override fun onDestroy(){canceled=true;worker.shutdownNow();super.onDestroy()}
}
