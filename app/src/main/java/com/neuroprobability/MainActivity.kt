package com.neuroprobability

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.Gravity
import android.widget.*
import android.util.AtomicFile

class MainActivity:Activity(){
    private lateinit var archive:Archive
    private lateinit var panel:LinearLayout
    private lateinit var main:LinearLayout
    private var tab=13
    private val navigation=mutableListOf<Int>()
    private lateinit var screenScroll:ScrollView
    private lateinit var gamePicker:Spinner
    private lateinit var viewPicker:Spinner
    private val pageNames=listOf("Agenți / Hărți","Statistici","Arhivă / Adaugă manual","Actualizări","Antrenament","Seturi experimentale / Live","Evoluție","Backup ZIP","Audit / Diagnostic","Strategii / Integritate","Research / Stability","Memorie JSON","Generații / Recuperare","Acasă","Setări","Laborator avansat","Optimizare rețea","Neural Evolution 3.6 (arhivat)","Statistical Edition 3.9","Tablou statistic","Eurojackpot","Laborator M50 / M100","Signal Research")
    private fun go(page:Int,remember:Boolean=true){
        if(page !in listOf(2,13,14,18,19,20,21,22))return
        if(tab!=page&&remember){navigation.add(tab);if(navigation.size>40)navigation.removeAt(0)}
        tab=page;tabs.setSelection(page);showTab();ExternalVault.request(this);screenScroll.post{screenScroll.scrollTo(0,0)}
    }
    private fun home(){navigation.clear();go(13,false)}
    private fun backPage(){if(navigation.isNotEmpty())go(navigation.removeAt(navigation.lastIndex),false) else if(tab!=13)home() else android.app.AlertDialog.Builder(this).setTitle("Închizi NeuroProbability?").setMessage("Memoria salvată rămâne pe telefon.").setNegativeButton("Rămâi",null).setPositiveButton("Ieșire"){_,_->finish()}.show()}
    @Suppress("DEPRECATION") override fun onBackPressed(){backPage()}
    private fun vaultPanel(parent:LinearLayout){
        val c=card(parent,"Memorie externă · ambele jocuri",uiGreen)
        uiText(c,ExternalVault.status(this),if(ExternalVault.status(this).contains("eșuat"))uiRed else uiGreen,14f,true)
        uiText(c,"Director: ${ExternalVault.folder(this)?:"neales"}\nUltima copie: ${ExternalVault.lastFile(this)}\nData: ${localTime(ExternalVault.lastTime(this))}",uiMuted,12f)
        uiText(c,"Copiile ZIP includ hărți, istoric, sesiuni, generații și setări. Rămân în directorul ales după dezinstalare. Exportul JSON individual este în continuare disponibil.",uiMuted,13f)
        uiButton(c,"Alege directorul de salvare"){if(training||syncing){Toast.makeText(this,"Oprește antrenamentul și așteaptă sincronizarea",Toast.LENGTH_LONG).show()}else startActivityForResult(android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE).apply{addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION or android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or android.content.Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)},706)}
        if(ExternalVault.folder(this)!=null){
            uiButton(c,"Recuperează ultima copie verificată"){findVaultCopy()}
            uiButton(c,if(ExternalVault.enabled(this))"Oprește salvarea automată" else "Activează salvarea automată a memoriei actuale"){
                if(ExternalVault.enabled(this)){ExternalVault.disable(this);showTab()}else android.app.AlertDialog.Builder(this).setTitle("Salvezi memoria actuală?").setMessage("Dacă ai reinstalat aplicația, recuperează mai întâi copia veche. Copiile precedente nu sunt șterse.").setNegativeButton("Anulează",null).setPositiveButton("Activează"){_,_->ExternalVault.enable(this);showTab()}.show()
            }
            if(ExternalVault.enabled(this))uiButton(c,"Salvează acum / verifică starea"){if(!training&&!syncing){pause();ExternalVault.request(this);Toast.makeText(this,"Salvare solicitată. Verifică starea după finalizare.",Toast.LENGTH_LONG).show()}else Toast.makeText(this,"Așteaptă terminarea operației curente.",Toast.LENGTH_SHORT).show()}
            uiButton(c,"Reîmprospătează starea salvării"){showTab()}
        }
    }
    private var vaultReading=false
    private fun findVaultCopy(){
        if(vaultReading||training||syncing||running){Toast.makeText(this,"Oprește activitatea curentă înainte de recuperare.",Toast.LENGTH_LONG).show();return}
        val tree=ExternalVault.folder(this)?:return;vaultReading=true
        Thread{val result=runCatching{ExternalVault.latest(applicationContext,tree)};runOnUiThread{
            vaultReading=false;if(isFinishing||isDestroyed||ExternalVault.folder(this)!=tree)return@runOnUiThread
            result.onSuccess{copy->if(copy==null){android.app.AlertDialog.Builder(this).setTitle("Director fără copii").setMessage("Activezi salvarea automată în acest director?").setNegativeButton("Nu",null).setPositiveButton("Da"){_,_->ExternalVault.enable(this);showTab()}.show()}else{
                android.app.AlertDialog.Builder(this).setTitle("Copie externă găsită").setMessage("${copy.name}\nRestaurarea înlocuiește memoria locală a ambelor jocuri și setările. Se păstrează o copie locală anterioară dacă există.").setNegativeButton("Anulează",null).setPositiveButton("Restaurează"){_,_->
                    try{require(!training&&!syncing&&!running&&!backupInProgress&&!SyncStore.hasValidation()){"Sistem ocupat; repetă recuperarea"};ExternalVault.restore(this,copy);automaticLive=prefs.getBoolean("automaticLive",false);filterPatterns=prefs.getBoolean("filterPatterns",false);val g=if(prefs.getString("ui-game","EURO")=="LOTTO")Game.LOTTO else Game.EURO;engine=load(g);loadExtra(g);loadArchive();loadLabs();selected=0;selectedExtra=-1;remaining=0;gamePicker.setSelection(if(g==Game.EURO)0 else 1);ExternalVault.enable(this);render();home();Toast.makeText(this,"Memoria ambelor jocuri a fost restaurată.",Toast.LENGTH_LONG).show()}catch(e:Exception){logError(e);Toast.makeText(this,"Recuperare: ${e.message}",Toast.LENGTH_LONG).show()}
                }.show()
            }}.onFailure{Toast.makeText(this,"Citire backup: ${it.message}",Toast.LENGTH_LONG).show()}
        }}.start()
    }
    private fun gameName(g:Game)=if(g==Game.EURO)"Eurojackpot 5/50" else "Lotto 6/49"
    private fun selectGame(g:Game){
        if(neuralBusy||training||syncing||backupInProgress){Toast.makeText(this,"Oprește activitatea curentă înainte de schimbarea jocului.",Toast.LENGTH_SHORT).show();return}
        if(engine.game!=g){remaining=0;pause();engine=load(g);prefs.edit().putString("ui-game",g.name).apply();loadExtra(g);loadArchive();loadLabs();historical=false;selected=0;selectedExtra=-1;gamePicker.setSelection(if(g==Game.EURO)0 else 1);render()};home()
    }
    private fun signingFingerprint():String=try{
        @Suppress("DEPRECATION") val signatures=if(android.os.Build.VERSION.SDK_INT>=28)packageManager.getPackageInfo(packageName,android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners else packageManager.getPackageInfo(packageName,android.content.pm.PackageManager.GET_SIGNATURES).signatures
        signatures?.joinToString("\n"){sig->PortableState.digest(sig.toByteArray()).uppercase().chunked(2).joinToString(":")}?:"Indisponibil"
    }catch(e:Exception){"Indisponibil"}

    // V2.2: presentation state only. The probability engine is unchanged.
    private var statsWindow=50
    private var statsDetailed=false
    private var agentDetailed=false
    private var mapDetailed=true
    private val labReadErrors=mutableMapOf<String,String>()
    private val uiGreen=Color.rgb(108,235,174)
    private val uiAmber=Color.rgb(255,199,112)
    private val uiRed=Color.rgb(255,142,146)
    private val uiBlue=Color.rgb(132,190,255)
    private val uiMuted=Color.rgb(180,198,211)
    private fun rounded(fill:Int,stroke:Int=Color.TRANSPARENT,radius:Int=12)=android.graphics.drawable.GradientDrawable().apply{setColor(fill);cornerRadius=dp(radius).toFloat();if(stroke!=Color.TRANSPARENT)setStroke(dp(1),stroke)}
    private fun uiText(parent:LinearLayout,value:String,color:Int=Color.WHITE,size:Float=14f,bold:Boolean=false):TextView{
        val v=TextView(this).apply{text=value;textSize=size;setTextColor(color);setLineSpacing(dp(2).toFloat(),1.05f);setPadding(0,dp(3),0,dp(3));if(bold)setTypeface(null,android.graphics.Typeface.BOLD)}
        parent.addView(v,LinearLayout.LayoutParams(-1,-2));return v
    }
    private fun card(parent:LinearLayout,title:String,accent:Int=uiBlue):LinearLayout{
        val c=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(13),dp(10),dp(13),dp(12));background=rounded(Color.rgb(22,35,46),Color.rgb(47,65,78))}
        parent.addView(c,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)});uiText(c,title,accent,16f,true);return c
    }
    private fun uiButton(parent:LinearLayout,title:String,action:()->Unit){parent.addView(Button(this).apply{text=title;textSize=14f;setAllCaps(false);minHeight=dp(48);minimumHeight=dp(48);setTextColor(Color.WHITE);backgroundTintList=android.content.res.ColorStateList.valueOf(Color.rgb(38,59,72));setOnClickListener{action()}},LinearLayout.LayoutParams(-1,-2))}
    private fun tempColor(value:String)=when(value){"FIERBINTE"->uiRed;"CALD"->uiAmber;"RECE"->uiBlue;"FOARTE RECE"->Color.rgb(198,166,255);else->Color.rgb(218,228,235)}
    private fun tempLabel(value:String)=when(value){"FIERBINTE"->"Fierbinți";"CALD"->"Calde";"NEUTRU"->"Neutre";"RECE"->"Reci";"FOARTE RECE"->"Foarte reci";else->"Date insuficiente"}
    private fun chips(parent:LinearLayout,values:List<Int>,color:Int){
        if(values.isEmpty()){uiText(parent,"Niciun număr",uiMuted,13f);return}
        for(chunk in values.chunked(7)){
            val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL};parent.addView(row)
            for(n in chunk){row.addView(TextView(this).apply{text=n.toString();textSize=14f;gravity=Gravity.CENTER;setTypeface(null,android.graphics.Typeface.BOLD);setTextColor(color);background=rounded(Color.rgb(12,23,33),color,18)},LinearLayout.LayoutParams(0,dp(36),1f).apply{setMargins(dp(2),dp(3),dp(2),dp(3))})}
            repeat(7-chunk.size){row.addView(View(this),LinearLayout.LayoutParams(0,dp(36),1f))}
        }
    }
    private fun dateTime(ms:Long)=if(ms<=0)"—" else localTime(java.time.Instant.ofEpochMilli(ms).toString())
    private fun savedState(parent:LinearLayout,g:Game,kind:String){
        val f=java.io.File(filesDir,"lab-$kind-${g.name}.bin")
        val problem=synchronized(labReadErrors){labReadErrors["$g-$kind"]};if(problem!=null){uiText(parent,"Atenție: memoria $kind nu a putut fi citită. $problem",uiRed,13f,true);return}
        if(f.isFile && f.length()>0){uiText(parent,"Fișier local prezent · ${dateTime(f.lastModified())}",uiGreen,13f);uiText(parent,"Memoria internă privată / ${f.name}",uiMuted,12f)}
        else uiText(parent,"Nu există încă un fișier local pentru această memorie.",uiAmber,13f)
    }
    private fun exportStatus(parent:LinearLayout,g:Game){
        val name=prefs.getString("ui-export-name-$g",null)
        if(name==null)uiText(parent,"Export JSON extern: neînregistrat",uiMuted,13f)
        else {uiText(parent,"Ultimul export JSON reușit: ${prefs.getString("ui-export-time-$g","—")}",uiGreen,13f);uiText(parent,name,uiMuted,13f);uiButton(parent,"Detalii locație export"){android.app.AlertDialog.Builder(this).setTitle("Ultimul export JSON").setMessage("Fișier: $name\nLocație selectată în Android:\n${prefs.getString("ui-export-uri-$g","—")}\n\nFișierul poate fi mutat sau șters din aplicația Fișiere.").setPositiveButton("Închide",null).show()}}
    }
    private fun documentName(uri:android.net.Uri):String=try{contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}?:uri.lastPathSegment?:uri.toString()}catch(_:Exception){uri.toString()}
    private fun trainingCard(parent:LinearLayout,g:Game,h:Lab,a:Archive){
        val total=a.draws.size;val remaining=Session.remaining(h,a.draws);val processed=total-remaining
        val color=if(total==0||processed==0)uiRed else if(remaining==0)uiGreen else uiAmber
        val label=if(total==0)"Bază goală" else if(processed==0)"Neantrenat" else if(remaining==0)"Antrenament complet" else "Antrenament parțial"
        uiText(parent,label,color,16f,true);uiText(parent,"$processed / $total extrageri procesate",color,20f,true)
        parent.addView(ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=maxOf(1,total);progress=processed;progressTintList=android.content.res.ColorStateList.valueOf(color)},LinearLayout.LayoutParams(-1,dp(12)))
        uiText(parent,"Rămase: $remaining · ultima procesată: ${h.lastDate?:"—"}",uiMuted,13f)
        h.lastDate?.let{date->val prior=a.draws.lastOrNull{it.date<date}?.date;uiText(parent,"Context înaintea ultimei evaluări: ${prior?:"—"}\nUltima evaluare istorică și calibrare: $date",uiMuted,12f)};if(processed==0&&total>0)uiText(parent,"Dacă ai antrenat anterior, verifică exportul JSON înainte de a reîncepe.",uiAmber,12f)
        savedState(parent,g,"history")
    }
    private fun pct(v:Double)=String.format(java.util.Locale.US,"%.2f%%",100*v)
    private fun agentCards(parent:LinearLayout,agents:List<Agent>,prefix:String,details:Boolean){
        val avg=agents.map{it.rate}.average()
        for(a in agents.sortedWith(compareByDescending<Agent>{it.rate}.thenBy{it.id})){
            val color=if(a.rounds==0)uiMuted else if(a.rate>avg)uiGreen else Color.WHITE
            uiText(parent,"$prefix${a.id}     ${if(a.rounds==0)"—" else pct(a.rate)}     ${a.hits}/${a.rounds}",color,15f,true)
            if(details){uiText(parent,Integrity.describe(a),uiMuted,12f);uiText(parent,"Memorie 25: ${a.window(25).let{"${it.first}/${it.second}"}} · 100: ${a.window(100).let{"${it.first}/${it.second}"}}",uiMuted,12f)}
        }
    }
    private fun statisticsPage(){
        val top=card(panel,"Statistici · ${gameName(engine.game)}")
        uiText(top,"${archive.draws.size} extrageri în arhivă · ${archive.draws.lastOrNull()?.date?:"—"}",uiMuted)
        val windows=listOf(10,25,50,100,500,Int.MAX_VALUE)
        val choice=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,windows.map{if(it==Int.MAX_VALUE)"Tot istoricul" else "Ultimele $it extrageri"});setSelection(windows.indexOf(statsWindow).coerceAtLeast(0));onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:View?,pos:Int,id:Long){if(statsWindow!=windows[pos]){statsWindow=windows[pos];showTab()}}}}
        top.addView(choice);uiButton(top,if(statsDetailed)"Mod simplu" else "Detalii pe fiecare număr"){statsDetailed=!statsDetailed;showTab()}
        uiText(top,"Categoriile descriu frecvențele observate în intervalul ales. Pragurile existente ±1 și ±2 sunt păstrate.",uiMuted,12f)
        val categories=listOf("FIERBINTE","CALD","NEUTRU","RECE","FOARTE RECE","—")
        fun pool(title:String,range:IntRange,rows:List<Set<Int>>,prob:Double){
            val tail=rows.takeLast(minOf(statsWindow,rows.size));val counts=range.associateWith{n->tail.count{n in it}};val states=range.associateWith{n->temperature(counts.getValue(n),tail.size,prob)}
            val c=card(panel,title);uiText(c,"${tail.size} extrageri analizate",uiMuted,13f)
            for(cat in categories){val ns=range.filter{states[it]==cat};if(cat=="—"&&ns.isEmpty())continue;uiText(c,"${tempLabel(cat)} · ${ns.size}",tempColor(cat),14f,true);chips(c,ns,tempColor(cat))}
            if(rows.isNotEmpty()){
                uiText(c,"Cele mai frecvente din interval",uiMuted,12f,true);chips(c,range.sortedWith(compareByDescending<Int>{counts.getValue(it)}.thenBy{it}).take(5),uiAmber)
                uiText(c,"Cele mai absente (istoric disponibil)",uiMuted,12f,true);chips(c,range.sortedWith(compareByDescending<Int>{n->rows.asReversed().indexOfFirst{n in it}.let{if(it<0)rows.size else it}}.thenBy{it}).take(5),uiBlue)
            }
            if(statsDetailed){val d=card(panel,"Detalii · $title");for(n in range){val gap=rows.asReversed().indexOfFirst{n in it};uiText(d,"$n · ${states.getValue(n)} · ${counts.getValue(n)}/${tail.size}",tempColor(states.getValue(n)),15f,true);uiText(d,"Apariții 10 / 25 / 50 / 100 / 500: "+listOf(10,25,50,100,500).joinToString(" / "){w->rows.takeLast(w).count{n in it}.toString()}+"\nTotal: ${rows.count{n in it}} · absență: ${if(gap<0)rows.size else gap}",uiMuted,12f)}}
        }
        pool("Numere principale",1..engine.game.size,archive.draws.map{it.numbers},engine.game.drawn.toDouble()/engine.game.size)
        pool(if(engine.game==Game.EURO)"Numere Euro · regim actual" else "Superzahl",if(engine.game==Game.EURO)1..12 else 0..9,archive.draws.filter{simExtra.eligible(it)}.map{it.extra},simExtra.agents.size.toDouble()/simExtra.size)
    }
    private var replayResult="—"
    private var replayRunning=false
    private var exportCsv:String?=null
    private var exportJson:String?=null
    private var exportGame:Game?=null
    private fun logError(e:Throwable){try{val f=java.io.File(filesDir,"diagnostic.log");if(f.length()>128*1024)f.writeText("");f.appendText("${java.time.Instant.now()} ${e.stackTraceToString()}\n")}catch(_:Exception){}}
    private fun installCrashLog(){val previous=Thread.getDefaultUncaughtExceptionHandler();Thread.setDefaultUncaughtExceptionHandler{t,e->logError(e);previous?.uncaughtException(t,e)}}
    private lateinit var tabs:Spinner
    private var historical=false
    private var lab=Lab(Game.EURO)
    private var live=Lab(Game.EURO)
    private var simExtra=ExtraPool(Game.EURO)
    private var simExtraDraw=emptySet<Int>()
    private var selectedExtra=-1
    private lateinit var extraSummary:TextView
    private lateinit var extraGrid:GridLayout
    private fun extraFile(g:Game)=AtomicFile(java.io.File(filesDir,"sim-extra-${g.name}.bin"))
    private fun loadExtra(g:Game){simExtra=ExtraPool(g);simExtraDraw=emptySet();selectedExtra=-1;try{extraFile(g).openRead().use{raw->val d=java.io.DataInputStream(raw);val version=d.readInt();require(version in 1..3);simExtraDraw=List(d.readInt()){d.readInt()}.toSet();simExtra.load(d);if(version>=2)simExtra.loadIds(d,version>=3)}}catch(e:Exception){simExtra=ExtraPool(g);simExtraDraw=emptySet()}}
    private fun saveExtra(){val f=extraFile(engine.game);val raw=f.startWrite();try{val d=java.io.DataOutputStream(raw);d.writeInt(3);d.writeInt(simExtraDraw.size);simExtraDraw.forEach{d.writeInt(it)};simExtra.save(d);simExtra.saveIds(d);d.flush();f.finishWrite(raw)}catch(e:Exception){f.failWrite(raw);throw e}}
    private fun simulateExtra(){simExtra.propose(emptyList());simExtraDraw=(if(engine.game==Game.EURO)1..12 else 0..9).shuffled().take(simExtra.agents.size).toSet();simExtra.evaluate(simExtraDraw)}
    private fun fmt(values:Set<Int>)=if(values.isEmpty())"—" else values.sorted().joinToString(", ")
    private fun labFile(g:Game,kind:String)=AtomicFile(java.io.File(filesDir,"lab-$kind-${g.name}.bin"))
    @Synchronized private fun readLab(g:Game,kind:String)=try{labFile(g,kind).openRead().use{Lab.restore(g,it)}.also{ synchronized(labReadErrors){labReadErrors.remove("$g-$kind")} }}catch(e:java.io.FileNotFoundException){Lab(g)}catch(e:Exception){synchronized(labReadErrors){labReadErrors["$g-$kind"]=e.message?:"Citire eșuată"};logError(e);Lab(g)}
    @Synchronized private fun saveLab(l:Lab,kind:String){val f=labFile(l.game,kind);val o=f.startWrite();try{l.save(o);f.finishWrite(o);ExternalVault.request(this)}catch(e:Exception){f.failWrite(o);throw e}}
    private fun resolveLive(){if(prefs.getBoolean("statistical-edition-v37",false))return;val target=live.target ?: return;val row=archive.draws.firstOrNull{it.date==target} ?: return;if(live.resolve(row)){saveLab(live,"live");SyncStore.evolve(this,live)}}
    private fun loadLabs(){lab=readLab(engine.game,"history");live=readLab(engine.game,"live");resolveLive()}
    private var cursor=0
    private var syncing=false
    private var backupInProgress=false
    private var automaticLive=false
    private var filterPatterns=false
    private lateinit var network:View
    private lateinit var controls:LinearLayout
    private lateinit var otherControls:Button
    private var viewMode=0
    private fun shownEngine()=when(viewMode){1->lab.engine;2->live.engine;else->engine}
    private fun shownExtra()=when(viewMode){1->lab.extra;2->live.extra;else->simExtra}
    private fun modeLabel()=listOf("Simulation","Historical","Live")[viewMode]
    private fun dp(value:Int)=(value*resources.displayMetrics.density+0.5f).toInt()
    private val autoSync=object:Runnable{override fun run(){sync();handler.postDelayed(this,15*60*1000L)}}
    private val prefs by lazy{getSharedPreferences("updates",MODE_PRIVATE)}
    private var engine=Engine(Game.EURO)
    private val handler=Handler(Looper.getMainLooper())
    private var remaining=0
    private var running=false
    private var selected=0
    private lateinit var stats:TextView
    private lateinit var grid:GridLayout
    private lateinit var detail:TextView
    private lateinit var map:View
    private fun storage(g:Game)=AtomicFile(java.io.File(filesDir,"agents-${g.name}.bin"))
    private fun load(g:Game)=try{storage(g).openRead().use{Engine.restore(it)}.also{require(it.game==g)}}catch(e:java.io.FileNotFoundException){Engine(g)}catch(e:Exception){logError(e);Engine(g)}
    private fun save(){val f=storage(engine.game);var stream:java.io.FileOutputStream?=null;try{stream=f.startWrite();engine.save(stream);f.finishWrite(stream);saveExtra();ExternalVault.request(this)}catch(e:Exception){stream?.let{f.failWrite(it)};Toast.makeText(this,"Eroare salvare",Toast.LENGTH_SHORT).show()}}
    private val tick=object:Runnable{override fun run(){if(!running)return;repeat(minOf(remaining,if(historical)1 else 10)){if(historical){val rows=archive.draws;if(cursor>=rows.size){remaining=0;return@repeat};engine.propose(Profile(engine.game,rows.take(cursor)));engine.evaluate(rows[cursor].numbers);cursor++;prefs.edit().putString("last-history-${engine.game}",rows[cursor-1].date.toString()).apply()}else {engine.simulate();simulateExtra()};remaining--};render();if(remaining>0)handler.postDelayed(this,30)else{running=false;save();render()}}}
    private fun pause(){running=false;handler.removeCallbacks(tick);save();render()}
    private fun start(n:Int){historical=false;handler.removeCallbacks(tick);remaining=n;running=true;handler.post(tick)}
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
        installCrashLog()
        if(!prefs.getBoolean("statistical-edition-v37",false)){prefs.edit().putBoolean("statistical-edition-v37",true).putBoolean("automaticLive",false).putBoolean("auto-history-EURO",false).putBoolean("auto-history-LOTTO",false).apply()}
        automaticLive=prefs.getBoolean("automaticLive",false);filterPatterns=prefs.getBoolean("filterPatterns",false);engine=load(Game.LOTTO);prefs.edit().putString("ui-game","LOTTO").apply();loadExtra(engine.game);loadArchive();loadLabs();try{BackgroundSync.schedule(this);HistorySync.schedule(this)}catch(e:Exception){prefs.edit().putString("background-schedule-error",e.toString()).apply();Toast.makeText(this,"Sincronizare fundal indisponibilă",Toast.LENGTH_LONG).show()}
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(10),dp(12),dp(16));setBackgroundColor(Color.rgb(12,18,26))}
        val shell=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(Color.rgb(12,18,26))};val header=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(4),dp(12),dp(4))};shell.addView(header);val scroll=ScrollView(this).apply{addView(root);isFillViewport=true};screenScroll=scroll;shell.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));setContentView(shell);shell.setOnApplyWindowInsetsListener{v,i->if(android.os.Build.VERSION.SDK_INT>=30){val b=i.getInsets(android.view.WindowInsets.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom)};i}
        fun label(s:String)=TextView(this).apply{text=s;textSize=16f;setTextColor(Color.WHITE)}
        fun button(s:String,action:()->Unit){controls.addView(Button(this).apply{text=s;textSize=13f;setAllCaps(false);minHeight=dp(48);minimumHeight=dp(48);setPadding(8,8,8,8);backgroundTintList=android.content.res.ColorStateList.valueOf(Color.rgb(38,59,72));setOnClickListener{action()}})}
        header.addView(label("NEUROPROBABILITY / 4.2").apply{textSize=16f;setTextColor(Color.rgb(131,220,200))})
        fun navRow(parent:LinearLayout,items:List<Pair<String,()->Unit>>){val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL};for((name,action) in items){row.addView(Button(this).apply{text=name;textSize=12f;setAllCaps(false);minHeight=dp(44);minimumHeight=dp(44);setPadding(dp(3),0,dp(3),0);backgroundTintList=android.content.res.ColorStateList.valueOf(Color.rgb(38,59,72));setOnClickListener{action()}},LinearLayout.LayoutParams(0,dp(48),1f))};parent.addView(row)}
        navRow(header,listOf("Înapoi" to {backPage()},"Acasă" to {home()},"Setări" to {go(14)}))
        val bottom=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};shell.addView(bottom)
        navRow(bottom,listOf("Extrageri" to {go(2)},"Statistici" to {go(19)},"Eurojackpot" to {go(20)}))
        val mode=Spinner(this);gamePicker=mode;mode.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("Eurojackpot 5/50","Lotto 6/49"));mode.setSelection(if(engine.game==Game.EURO)0 else 1);header.addView(mode);mode.visibility=View.GONE
        tabs=Spinner(this);tabs.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,pageNames);tabs.setSelection(tab);header.addView(tabs);tabs.visibility=View.GONE
        panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};root.addView(panel);main=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};root.addView(main)
        val views=Spinner(this);viewPicker=views;views.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("Simulation · hartă","Historical · hartă","Live · hartă"));main.addView(views)
        stats=label("").apply{setTextColor(uiBlue);textSize=14f;setPadding(dp(10),dp(8),dp(10),dp(8));background=rounded(Color.rgb(22,35,46))};main.addView(stats)
        network=object:View(this@MainActivity){
            val p=Paint(3)
            private fun cols(n:Int)=if(n<=9)3 else if(n<=27)6 else 9
            private fun pos(i:Int,n:Int):Pair<Float,Float>{val columns=cols(n);val rows=(n+columns-1)/columns;return ((i%columns+0.5f)*width/columns) to ((i/columns+0.5f)*height/rows)}
            override fun onDraw(c:Canvas){super.onDraw(c);val all=shownEngine().agents;val avg=all.map{it.rate}.average();val chosen=selected.coerceIn(0,all.lastIndex);val node=all[chosen];val (cx,cy)=pos(chosen,all.size);val r=minOf(width.toFloat()/cols(all.size),height.toFloat()/((all.size+cols(all.size)-1)/cols(all.size)))*0.20f
                p.color=Color.rgb(224,130,62);p.alpha=if(running&&viewMode==0)(70+45*(1+kotlin.math.sin(android.os.SystemClock.uptimeMillis()/150.0))).toInt() else 110;p.strokeWidth=dp(1).toFloat();val peers=all.indices.filter{it!=chosen}.sortedBy{i->node.strategy.indices.sumOf{k->kotlin.math.abs(node.strategy[k]-all[i].strategy[k])}}.take(5);for(i in peers){val (x,y)=pos(i,all.size);c.drawLine(cx,cy,x,y,p)};p.alpha=255
                for(i in all.indices){val (x,y)=pos(i,all.size);val good=all[i].rounds>=20&&all[i].rate>avg;p.color=if(good)Color.rgb(70,235,160) else Color.rgb(215,225,230);p.style=Paint.Style.STROKE;p.strokeWidth=if(i==chosen)dp(3).toFloat() else dp(1).toFloat();c.drawCircle(x,y,r,p);p.style=Paint.Style.FILL;c.drawCircle(x,y,r*0.40f,p);p.textAlign=Paint.Align.CENTER;p.textSize=if(all.size>27)dp(8).toFloat() else dp(11).toFloat();c.drawText("A${all[i].id}",x,y+r+p.textSize,p)};if(running&&viewMode==0)postInvalidateDelayed(80)
            }
            override fun onTouchEvent(event:android.view.MotionEvent):Boolean{if(event.action==android.view.MotionEvent.ACTION_UP){val all=shownEngine().agents;selected=all.indices.minByOrNull{i->val (x,y)=pos(i,all.size);(x-event.x)*(x-event.x)+(y-event.y)*(y-event.y)}?:0;selectedExtra=-1;showDetail();invalidate();performClick()};return true}
            override fun performClick():Boolean{super.performClick();return true}
        };main.addView(network,LinearLayout.LayoutParams(-1,dp(170)))
        main.addView(label("Verde: performanță peste media grupului · alb: restul · linii: strategii similare").apply{textSize=11f;setTextColor(Color.LTGRAY)})
        grid=GridLayout(this).apply{columnCount=3};main.addView(grid)
        extraSummary=label("");main.addView(extraSummary)
        extraGrid=GridLayout(this).apply{columnCount=3};main.addView(extraGrid)
        detail=label("").apply{textSize=14f;setPadding(dp(10),dp(8),dp(10),dp(8));background=rounded(Color.rgb(22,35,46))};main.addView(detail)
        map=object:View(this@MainActivity){val paint=Paint(3);override fun onDraw(c:Canvas){super.onDraw(c);val a=if(selectedExtra>=0)shownExtra().agents[selectedExtra] else shownEngine().agents[selected.coerceIn(0,shownEngine().agents.lastIndex)];val cols=if(selectedExtra>=0)6 else 10;val rows=(a.size+cols-1)/cols;val dx=width/cols.toFloat();val dy=height/rows.toFloat()
            fun x(n:Int)=((n-1)%cols+0.5f)*dx
            fun y(n:Int)=((n-1)/cols+0.5f)*dy
            val segments=a.last?.path?.zipWithNext().orEmpty()
            for((u,v) in segments){val w=a.edges[u-1][v-1];paint.color=if(w>1.02)uiGreen else if(w<0.98)uiRed else uiAmber;paint.strokeWidth=dp(2).toFloat();c.drawLine(x(u),y(u),x(v),y(v),paint)}
            // Animate the actual last decision path, not invented inter-agent messages.
            if(segments.isNotEmpty()&&isShown){val phase=(android.os.SystemClock.uptimeMillis()%2400L)/2400f*segments.size;val index=phase.toInt().coerceIn(0,segments.lastIndex);val t=phase-index;val (u,v)=segments[index];paint.color=Color.WHITE;c.drawCircle(x(u)+(x(v)-x(u))*t,y(u)+(y(v)-y(u))*t,dp(4).toFloat(),paint);if(running&&viewMode==0)postInvalidateDelayed(80)}
            for(n in 1..a.size){paint.color=if(a.weights[n-1]>1.02)Color.rgb(65,220,150)else Color.LTGRAY;c.drawCircle(x(n),y(n),minOf(dx,dy)*0.26f,paint);paint.color=Color.BLACK;paint.textSize=minOf(dx,dy)*0.30f;paint.textAlign=Paint.Align.CENTER;c.drawText((if(selectedExtra>=0)shownExtra().display(n) else n).toString(),x(n),y(n)+paint.textSize/3,paint)}}}
        main.addView(map,LinearLayout.LayoutParams(-1,dp(155)))
        uiText(main,"Traseu real · verde: conexiune peste 1 · roșu: sub 1 · portocaliu: neutră",uiMuted,11f)
        uiButton(main,"Arată / ascunde harta internă și detaliile"){mapDetailed=!mapDetailed;map.visibility=if(mapDetailed)View.VISIBLE else View.GONE;detail.visibility=if(mapDetailed)View.VISIBLE else View.GONE}
        controls=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};main.addView(controls)
        otherControls=Button(this).apply{setAllCaps(false);setOnClickListener{tabs.setSelection(if(viewMode==1)4 else 5)}};main.addView(otherControls)
        // V3.6: no simulated-draw training buttons in the map screen.
        button("Pauză"){pause()};button("Continuă"){if(remaining>0){running=true;handler.removeCallbacks(tick);handler.post(tick)}};button("Stop"){remaining=0;pause()}

        button("Resetare"){android.app.AlertDialog.Builder(this).setMessage("Ștergi memoria acestui mod?").setNegativeButton("Nu",null).setPositiveButton("Da"){_,_->remaining=0;pause();engine=Engine(engine.game);simExtra=ExtraPool(engine.game);simExtraDraw=emptySet();selectedExtra=-1;cursor=0;prefs.edit().remove("last-history-${engine.game}").apply();selected=0;save();render()}.show()}
        views.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:View?,pos:Int,id:Long){viewMode=pos;selected=0;selectedExtra=-1;render()}}

        tabs.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:View?,pos:Int,id:Long){if(pos in listOf(2,13,14,18,19,20,21,22)&&tab!=pos){navigation.add(tab);if(navigation.size>40)navigation.removeAt(0);tab=pos;showTab();scroll.post{scroll.scrollTo(0,0)}}}}
        render();showTab()
    }
    override fun onStart(){super.onStart();SyncStore.uiActive=true;if(!backupInProgress){SyncStore.foreground={g,rows->applyIncoming(g,rows)};SyncStore.stateChanged={g->if(engine.game==g){live=SyncStore.readLive(this,g);render();if(tab==5||tab==13)showTab()}};loadArchive();loadLabs();prepareAutomatic(live,archive);render();showTab();handler.removeCallbacks(autoSync);handler.post(autoSync);ExternalVault.request(this)}}
    override fun onStop(){super.onStop();SyncStore.uiActive=false;SyncStore.foreground=null;SyncStore.stateChanged=null;trainingStop=true;handler.removeCallbacks(autoSync);pause()}
    private fun render(){
        if(prefs.getBoolean("statistical-edition-v37",false))return
        val row=archive.draws.lastOrNull();val e=shownEngine();val extra=shownExtra();selected=selected.coerceIn(0,e.agents.lastIndex);if(selectedExtra !in extra.agents.indices)selectedExtra=-1
        controls.visibility=if(viewMode==0)View.VISIBLE else View.GONE;otherControls.visibility=if(viewMode==0)View.GONE else View.VISIBLE;otherControls.text=if(viewMode==1)"Deschide Learning" else "Deschide Live / Extra"
        stats.text="${modeLabel()} · Runde: ${e.round} · Agenți: ${e.agents.size} + ${extra.agents.size}\nBază: ${row?.date?:"—"}\nPrincipale: ${fmt(row?.numbers?:emptySet())}\nExtra: ${fmt(row?.extra?:emptySet())}\n"+when(viewMode){1->"Evaluare istorică: ${lab.lastDate?:"—"} | ${fmt(e.lastDraw)}";2->"Țintă Live: ${live.target?:"—"} | Ultima evaluare: ${live.lastDate?:"—"}";else->"Ultima simulare: ${fmt(engine.lastDraw)} | Extra: ${fmt(simExtraDraw)}\nRămase: $remaining"}+(if(e.agents.size>e.game.size)"\nGrupuri de selecții · suprapuneri între grupuri" else "")
        grid.removeAllViews();extraGrid.removeAllViews();grid.visibility=if(e.agents.size>27)View.GONE else View.VISIBLE
        fun cell(parent:GridLayout,a:Agent,name:String,value:String,avg:Double,action:()->Unit){val v=TextView(this).apply{text="◎ $name\n$value · ${a.hits}/${a.rounds}";gravity=Gravity.CENTER;setPadding(6,7,6,7);textSize=13f;setTextColor(if(a.rounds>=20&&a.rate>avg)Color.rgb(65,220,150)else Color.WHITE);setOnClickListener{action();network.invalidate()}};parent.addView(v,GridLayout.LayoutParams().apply{width=0;columnSpec=GridLayout.spec(GridLayout.UNDEFINED,1f)})}
        val avg=e.agents.map{it.rate}.average();if(e.agents.size<=27)e.agents.forEachIndexed{i,a->cell(grid,a,"A${a.id}",a.last?.number?.toString()?:"—",avg){selected=i;selectedExtra=-1;showDetail()}}
        extraSummary.text="Agenți extra · ${modeLabel()}\nLive: ${live.target?:"—"} | A: ${live.engine.agents.mapNotNull{it.last?.number}.joinToString().ifEmpty{"—"}} | E: ${live.extra.agents.mapNotNull{it.last?.number?.let{n->live.extra.display(n)}}.joinToString().ifEmpty{"—"}}"
        val extraAvg=extra.agents.map{it.rate}.average();extra.agents.forEachIndexed{i,a->cell(extraGrid,a,"E${a.id}",a.last?.number?.let{extra.display(it).toString()}?:"—",extraAvg){selectedExtra=i;showDetail()}}
        network.invalidate();showDetail()
    }
    private fun loadArchive(){archive=Archive(engine.game);val file=archiveFile(engine.game);try{file.openRead().bufferedReader().use{archive.merge(archive.parse(it.readText()))}}catch(e:java.io.FileNotFoundException){}catch(e:Exception){Toast.makeText(this,"Eroare baza locală: ${e.message}",Toast.LENGTH_LONG).show()};reindex()}
    private fun reindex(){val date=prefs.getString("last-history-${engine.game}",null);cursor=if(date==null)0 else archive.draws.count{it.date.toString()<=date}}
    private fun archiveFile(g:Game)=AtomicFile(java.io.File(filesDir,"draws-${g.name}.csv"))
    private fun persist(a:Archive){val f=archiveFile(a.game);val out=f.startWrite();try{out.write(a.csv().toByteArray());f.finishWrite(out);ExternalVault.request(this)}catch(e:Exception){f.failWrite(out);throw e}}
    private fun readArchive(g:Game):Archive{val a=Archive(g);try{archiveFile(g).openRead().bufferedReader().use{a.merge(a.parse(it.readText()))}}catch(e:java.io.FileNotFoundException){};return a}
    private fun applyIncoming(g:Game,rows:List<Draw>){SyncStore.ingest(this,g,rows);if(g==Game.LOTTO)runCatching{statisticalRefresh(SyncStore.readArchive(this,g).draws)}.onFailure{logError(it)};if(engine.game==g){archive=SyncStore.readArchive(this,g);live=SyncStore.readLive(this,g);reindex();render()};if(tab in listOf(2,13,18,19,20))showTab()}
    private fun sync(only:Game=Game.LOTTO){if(syncing||backupInProgress)return;syncing=true;if(tab==3)showTab();Thread{for(g in listOf(only)){try{val a=Archive(g);a.merge(a.parse(BackgroundSync.download(g),true));val incoming=a.draws;runOnUiThread{try{val callback=SyncStore.foreground;if(callback!=null)callback(g,incoming) else SyncStore.ingest(this,g,incoming)}catch(e:Exception){prefs.edit().putString("status-$g","Eroare: ${e.message}").apply()}}}catch(e:Exception){runOnUiThread{prefs.edit().putString("status-$g","Offline / ${e.message}").apply()}}};runOnUiThread{syncing=false;if(tab in listOf(2,13,18,19,20))showTab()}}.start()}
    private fun localTime(raw:String?):String=try{java.time.Instant.parse(raw).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss"))}catch(e:Exception){"—"}
    private var comparisonDetail=9
    private var comparisonAdvanced=false
    private var comparisonAll=false
    private fun drawRoute(parent:LinearLayout,path:List<Int>,actual:Set<Int>,edgeChanges:List<Double>){
        if(path.isEmpty())return
        parent.addView(object:View(this@MainActivity){
            private val p=Paint(3)
            override fun onDraw(canvas:Canvas){super.onDraw(canvas);if(width<=0)return
                val r=minOf(dp(12).toFloat(),width.toFloat()/(path.size*3));val step=(width-2*r)/maxOf(1,path.size-1);val y=height/2f
                for(i in 0 until path.lastIndex){val delta=edgeChanges.getOrNull(i)?:0.0;p.color=if(delta>0)uiGreen else if(delta<0)uiRed else uiAmber;p.strokeWidth=dp(2).toFloat();canvas.drawLine(r+i*step,y,r+(i+1)*step,y,p)}
                path.forEachIndexed{i,n->val x=r+i*step;p.color=if(n in actual)uiGreen else Color.rgb(45,65,78);canvas.drawCircle(x,y,r,p);p.color=if(n in actual)Color.BLACK else Color.WHITE;p.textSize=dp(10).toFloat();p.textAlign=Paint.Align.CENTER;canvas.drawText(n.toString(),x,y-(p.ascent()+p.descent())/2,p)}
            }
        },LinearLayout.LayoutParams(-1,dp(38)))
    }
    private fun showCompactTraces(parent:LinearLayout,raw:String,last:Draw?){
        val blocks=Regex("(?m)^(?=[AE]\\d+:)").split(raw).filter{it.matches(Regex("(?s)^[AE]\\d+:.*"))}
        if(blocks.isEmpty()){uiText(parent,raw,uiMuted,12f);return}
        for(block in if(comparisonAll)blocks else blocks.take(12)){
            val lines=block.trim().lines();val first=lines.first();val n=first.substringAfter(':').trim().substringBefore(' ').toIntOrNull()
            val actual=if(first.startsWith("E"))last?.extra.orEmpty() else last?.numbers.orEmpty()
            val exact=n!=null&&n in actual;val color=if(exact)uiGreen else uiAmber
            uiText(parent,first,color,14f,true)
            val path=lines.firstOrNull{it.startsWith("Traseu:")}?.substringAfter(':')?.split('→')?.mapNotNull{it.trim().toIntOrNull()}.orEmpty()
            val deltaLine=lines.firstOrNull{it.startsWith("Δ pondere")}.orEmpty()
            val deltas=Regex("(\\d+)→(\\d+):\\s*(-?\\d+(?:\\.\\d+)?)").findAll(deltaLine).associate{m->(m.groupValues[1].toInt() to m.groupValues[2].toInt()) to m.groupValues[3].toDouble()}
            drawRoute(parent,path,actual,path.zipWithNext().map{deltas[it]?:0.0})
            val visited=path.filter{it in actual}.distinct();uiText(parent,"Noduri reale traversate: ${if(visited.isEmpty())"niciunul" else visited.joinToString()} · ${if(exact)"selecție exactă" else "selecție neconfirmată"}",uiMuted,12f)
            val before=Regex("pondere=(-?\\d+(?:\\.\\d+)?)").find(block)?.groupValues?.get(1)?.toDoubleOrNull()
            val delta=deltaLine.substringAfter("Δ pondere ").substringBefore(" ·").toDoubleOrNull()
            if(before!=null&&delta!=null)uiText(parent,"Pondere înainte / după (aprox.): %.4f → %.4f · Δ %+.4f".format(java.util.Locale.US,before,before+delta,delta),if(delta>=0)uiGreen else uiRed,12f)
            if(comparisonAdvanced)uiText(parent,lines.drop(2).joinToString("\n"),uiMuted,11f)
        }
        if(blocks.size>12)uiButton(parent,if(comparisonAll)"Arată primii 12 agenți" else "Arată toți cei ${blocks.size} agenți"){comparisonAll=!comparisonAll;showTab()}
    }
    private fun showNetworkReport(){
        val real=card(panel,"Populație reală · antrenament",uiGreen)
        val active=if(live.trainedUntil!=null)live.engine else lab.engine
        val collective=active.collective
        val collectiveCard=card(panel,"Inteligență colectivă · NeuroCoin virtual",uiBlue)
        val council=collective.council(active.agents).map{it.stableId}.toSet()
        uiText(collectiveCard,"${active.agents.size} activi · ${collective.archiveCount()} retrași în registru · ${collective.rounds} runde de dovezi colective · ${council.size} în consiliu",uiGreen,14f,true)
        uiText(collectiveCard,"NC: scor virtual fără valoare monetară. ± și nodurile traversate sunt diagnostice, nu reușite.",uiMuted,12f)
        active.agents.sortedByDescending{collective.member(it).credit}.take(if(comparisonAll)active.agents.size else 12).forEach{a->
            val m=collective.member(a);val c=card(collectiveCard,"A${a.id} · ${a.stableId.take(8)} · ${if(a.stableId in council)"Consiliu" else "Agent"}")
            uiText(c,"${m.credit.toInt()} NC · ${a.hits}/${a.rounds} exacte · ${m.pathHits} noduri reale",uiGreen,14f,true)
            uiText(c,"Trimise ${m.sent} · primite ${m.received} · Δ ${(-5..5).joinToString("  "){d->"${if(d>0)"+" else ""}$d:${m.offsets[50+d]}"}}",uiMuted,12f)
            val bar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=1000;progress=(m.credit/10).toInt().coerceIn(0,1000)};c.addView(bar)
        }
        if(active.agents.size>12)uiButton(collectiveCard,if(comparisonAll)"Primii 12" else "Toți agenții"){comparisonAll=!comparisonAll;showTab()}
        uiText(collectiveCard,"Ultimele comunicări la noduri comune",uiBlue,13f,true)
        if(collective.messages.isEmpty())uiText(collectiveCard,"Nicio comunicare validată în ultima rundă.",uiMuted,12f)
        else collective.messages.take(12).forEach{uiText(collectiveCard,it,uiMuted,12f)}
        val pattern=Regex("Populație (\\d+) → (\\d+)")
        val countsReal=lab.history.mapNotNull{pattern.find(it)?.groupValues?.get(2)?.toIntOrNull()}
        uiText(real,"${lab.engine.agents.size} agenți activi · ${countsReal.size} revizuiri înregistrate",uiGreen,15f,true)
        if(countsReal.size>1)real.addView(object:View(this@MainActivity){private val p=Paint(3);override fun onDraw(canvas:Canvas){super.onDraw(canvas);val left=dp(30).toFloat();val right=width-dp(10).toFloat();val top=dp(10).toFloat();val bottom=height-dp(15).toFloat();if(right<=left||bottom<=top)return;val ymax=maxOf(1,countsReal.maxOrNull()?:1)*1.1f;fun y(v:Int):Float=bottom-(bottom-top)*v/ymax
            p.color=uiMuted;p.textSize=dp(10).toFloat();for(k in 0..4){val v=(ymax*k/4).toInt();canvas.drawText(v.toString(),0f,y(v)+dp(3),p);canvas.drawLine(left,y(v),right,y(v),p)};p.color=uiGreen;p.strokeWidth=dp(2).toFloat();val dx=(right-left)/(countsReal.size-1);countsReal.zipWithNext().forEachIndexed{i,(a,b)->canvas.drawLine(left+i*dx,y(a),left+(i+1)*dx,y(b),p)}
        }},LinearLayout.LayoutParams(-1,dp(160)))
        lab.history.takeLast(5).forEach{line->pattern.find(line)?.let{uiText(real,line.substringBefore(':')+" · "+line.substring(it.range.first),uiMuted,12f)}}

        val g=engine.game;val rows=archive.draws;val n=if(live.trainedUntil!=null)live.engine.agents.size else lab.engine.agents.size
        val c=card(panel,"Optimizare · ${gameName(g)}",uiBlue)
        uiText(c,"Rețea activă: $n · replay separat, fără modificarea memoriei",uiGreen,14f,true)
        uiText(c,"Antrenament până la penultima extragere; ultima se verifică separat. Se măsoară reușitele exacte, nu apropierea numerică.",uiMuted,13f)
        val current=NetworkReports.current(this,g,rows,n)
        uiText(c,when{NetworkReports.busy(g)->"Comparație în curs";rows.size<241->"Minimum 241 extrageri";current->"Raport actualizat";else->"Raport neactualizat"},if(current)uiGreen else uiAmber,14f,true)
        prefs.getString(NetworkReports.key(g,"adaptive"),null)?.let{report->
            val adaptive=card(panel,"Populație adaptivă · ultima validare",uiGreen)
            val changes=report.lineSequence().mapNotNull{line->Regex("^\\d{4}-\\d{2}-\\d{2}: (\\d+) → (\\d+);").find(line)?.let{m->m.groupValues[1].toInt() to m.groupValues[2].toInt()}}.toList()
            val counts=if(changes.isEmpty())emptyList() else listOf(changes.first().first)+changes.map{it.second}
            uiText(adaptive,report.substringBefore("Evoluție în antrenament:").trim(),Color.WHITE,13f)
            if(counts.size>1){
                uiText(adaptive,"Populație în sandbox: ${counts.first()} → ${counts.last()} · rețea activă: $n",uiGreen,13f,true)
                adaptive.addView(object:View(this@MainActivity){private val p=Paint(3);override fun onDraw(canvas:Canvas){super.onDraw(canvas);val left=dp(34).toFloat();val right=width-dp(12).toFloat();val top=dp(10).toFloat();val bottom=height-dp(12).toFloat();if(right<=left||bottom<=top)return;val ymax=maxOf(1,counts.maxOrNull()?:1)*1.15f;fun y(v:Int):Float=bottom-(bottom-top)*v/ymax
                    p.textSize=dp(10).toFloat();p.textAlign=Paint.Align.LEFT;for(k in 0..4){val v=(ymax*k/4).toInt();p.color=Color.DKGRAY;p.strokeWidth=1f;canvas.drawLine(left,y(v),right,y(v),p);p.color=uiMuted;canvas.drawText(v.toString(),0f,y(v)+dp(3),p)}
                    val dx=(right-left)/(counts.size-1);p.color=uiGreen;p.strokeWidth=dp(2).toFloat();counts.zipWithNext().forEachIndexed{i,(a,b)->canvas.drawLine(left+i*dx,y(a),left+(i+1)*dx,y(b),p)};counts.forEachIndexed{i,v->canvas.drawCircle(left+i*dx,y(v),dp(3).toFloat(),p)}
                }},LinearLayout.LayoutParams(-1,dp(140)))
            }
            uiButton(adaptive,if(comparisonAdvanced)"Ascunde detaliile populației" else "Detalii populație și trasee"){comparisonAdvanced=!comparisonAdvanced;showTab()}
            if(comparisonAdvanced)uiText(adaptive,report.substringAfter("Evoluție în antrenament:",""),uiMuted,12f)
        }
        uiButton(c,"Compară referințele 9 / 27 / 81"){NetworkReports.request(this,g,rows,n){if(!isFinishing&&!isDestroyed&&tab==16&&engine.game==g)showTab()};showTab()}
        uiButton(c,"Reîmprospătează raportul"){showTab()}
        if(!current){prefs.getString(NetworkReports.key(g,"error"),null)?.let{uiText(c,it,uiRed,13f)};return}
        uiText(c,prefs.getString(NetworkReports.key(g,"summary"),"—")?:"—",Color.WHITE,13f)
        val lines=prefs.getString(NetworkReports.key(g,"graph"),"").orEmpty().split(';').map{line->line.split(',').mapNotNull{it.toDoubleOrNull()}}
        if(lines.size==3&&lines.all{it.size==6&&it.all{v->v.isFinite()&&v in 0.0..1.0}}){
            val graph=card(panel,"Rată de reușită · 6 intervale de 20 runde")
            val colors=listOf(uiBlue,uiAmber,uiGreen)
            for(i in 0..2)uiText(graph,"${NetworkComparison.sizes[i]} agenți",colors[i],12f,true)
            graph.addView(object:View(this@MainActivity){val p=Paint(3);override fun onDraw(canvas:Canvas){super.onDraw(canvas);val left=dp(38).toFloat();val right=width-dp(10).toFloat();val bottom=height-dp(20).toFloat();val top=dp(12).toFloat();if(right<=left||bottom<=top)return;val ymax=maxOf(0.20,lines.flatten().maxOrNull()?:0.20)*1.1;fun y(v:Double):Float { return (bottom-(bottom-top)*v/ymax).toFloat() }
                val dx=(right-left)/5; p.strokeWidth=dp(1).toFloat();p.textSize=dp(10).toFloat();p.textAlign=Paint.Align.LEFT;for(k in 0..4){val v=ymax*k/4;p.color=Color.DKGRAY;canvas.drawLine(left,y(v),right,y(v),p);p.color=uiMuted;canvas.drawText("%.0f%%".format(java.util.Locale.US,v*100),0f,y(v)+dp(4),p)};for(i in lines.indices){p.color=colors[i];p.strokeWidth=dp(2).toFloat();lines[i].zipWithNext().forEachIndexed{j,(a,b)->canvas.drawLine(left+j*dx,y(a),left+(j+1)*dx,y(b),p)};lines[i].forEachIndexed{j,v->canvas.drawCircle(left+j*dx,y(v),dp(3).toFloat(),p)}}}},LinearLayout.LayoutParams(-1,dp(200)))
        }
        val timeline=prefs.getString(NetworkReports.key(g,"timeline"),"").orEmpty().lines().map{it.split('|')}.filter{r->r.size==7&&r.drop(4).all{v->v.toDoubleOrNull()?.let{it.isFinite()&&it in 0.0..1.0}==true}}
        if(timeline.isNotEmpty()){
            val t=card(panel,"Istoric comparații · ${timeline.size} date")
            uiText(t,"Medii pe 120 runde · ultimele 60 comparații · albastru 9 / portocaliu 27 / verde 81",uiMuted,12f)
            if(timeline.size>1)t.addView(object:View(this@MainActivity){private val p=Paint(3);override fun onDraw(canvas:Canvas){super.onDraw(canvas);val vals=timeline.map{r->r.drop(4).map{it.toDouble()}};val left=dp(30).toFloat();val right=width-dp(8).toFloat();val bottom=height-dp(10).toFloat();val top=dp(10).toFloat();if(right<=left||bottom<=top)return;val ymax=maxOf(.15,vals.flatten().maxOrNull()?:.15)*1.1;fun y(v:Double):Float=(bottom-(bottom-top)*v/ymax).toFloat()
                val dx=(right-left)/(vals.size-1);val colors=listOf(uiBlue,uiAmber,uiGreen);p.textSize=dp(10).toFloat();p.textAlign=Paint.Align.LEFT
                for(k in 0..3){val value=ymax*k/3;p.color=Color.DKGRAY;p.strokeWidth=1f;canvas.drawLine(left,y(value),right,y(value),p);p.color=uiMuted;canvas.drawText("%.0f%%".format(java.util.Locale.US,value*100),0f,y(value)+dp(3),p)}
                for(i in 0..2){p.color=colors[i];p.strokeWidth=dp(2).toFloat();for(j in 1 until vals.size)canvas.drawLine(left+(j-1)*dx,y(vals[j-1][i]),left+j*dx,y(vals[j][i]),p)}
            }},LinearLayout.LayoutParams(-1,dp(140)))
            timeline.takeLast(5).asReversed().forEach{r->uiText(t,"${r[0]} · referință ${r[1]} · susținută ${r[2]} · ${r.drop(4).joinToString(" / "){pct(it.toDouble())}}",uiMuted,12f)}
        }
        val detailCard=card(panel,"Ultima extragere · trasee și modificări")
        uiText(detailCard,"Δ = alegere minus numărul real cel mai apropiat; ambele semne la egalitate. Traseele aparțin replay-ului, nu agenților Live. Apropierea nu schimbă scorul.",uiMuted,13f)
        for(size in NetworkComparison.sizes)uiButton(detailCard,"${if(comparisonDetail==size)"● " else ""}$size agenți · vezi traseele"){comparisonDetail=size;showTab()}
        uiText(detailCard,"Nod verde: număr real traversat · muchie verde/roșie: pondere crescută/scăzută.",uiMuted,12f)
        uiButton(detailCard,if(comparisonAdvanced)"Ascunde analiza matematică" else "Analiză matematică avansată"){comparisonAdvanced=!comparisonAdvanced;showTab()}
        showCompactTraces(detailCard,prefs.getString(NetworkReports.key(g,"detail-$comparisonDetail"),"—")?:"—",rows.lastOrNull())
    }
    private val neuralReports=mutableMapOf<Game,NeuralEvolution.Report>()
    @Volatile private var neuralBusy=false
    @Volatile private var neuralCancel=false
    private var neuralStatus=""
    private var neuralDetails=false
    private var statisticalKey:Pair<List<Draw>,List<StatisticalEdition.Agent>>?=null
    private var statisticalResults:List<StatisticalEdition.Result> = emptyList()
    private var statisticalTable:StatisticalEdition.Table?=null
    private fun statWindow()=prefs.getInt("stat38-window",100).let{if(it==50)50 else 100}
    private fun statStarted()=prefs.getBoolean("stat38-started",false)
    private fun statFormat(x:Double)=String.format(java.util.Locale.US,"%.2f",x)
    private fun statRate(e:StatisticalEdition.Evidence)=if(e.trials==0)"— (0 observații)" else "${e.hits}/${e.trials} (${statFormat(100.0*e.hits/e.trials)}%)"
    private fun statisticalAgents():List<StatisticalEdition.Agent> = (1..prefs.getInt("stat37-agents",6).coerceIn(5,StatisticalEdition.MAX_AGENTS)).map{id->
        val a=StatisticalEdition.defaultAgent(id);val v=prefs.getString("stat37-weights-$id",null)?.split(',')?.mapNotNull{it.toDoubleOrNull()};if(v?.size==5)runCatching{a.copy(weights=StatisticalEdition.Weights.from(v))}.getOrDefault(a) else a
    }
    private fun statisticalRefresh(rows:List<Draw>){
        if(!statStarted()||rows.size<statWindow())return
        val mainRows=StatisticalEdition.select(rows,statWindow()).map{Draw(it.date,it.numbers)};val agents=statisticalAgents();val key=mainRows to agents
        if(statisticalKey==key)return
        val t=StatisticalEdition.Table(mainRows,statWindow());val results=agents.map{t.generate(it)}
        val oldContext=prefs.getString("stat38-last-context",null)?.let{runCatching{java.time.LocalDate.parse(it)}.getOrNull()}
        if(oldContext!=null&&t.end>oldContext){val fresh=rows.filter{it.date>oldContext};prefs.edit().putString("stat38-new-draws","${fresh.size} extrageri noi de la $oldContext. Ultimele: "+fresh.takeLast(10).joinToString("\n"){d->"${d.date}: ${d.numbers.sorted().joinToString()}"}).apply()}
        var journal=statJournal()
        if(!prefs.getBoolean("stat39-migrated",false)){prefs.getString("stat37-pending",null)?.let{raw->journal=StatisticalEdition.record(journal,StatisticalEdition.legacy(raw))}}
        val settled=StatisticalEdition.settle(journal,rows)
        val latest=settled.lastOrNull{it.evaluated!=null}
        val recorded=StatisticalEdition.record(settled,StatisticalEdition.capture(t,results,java.time.Instant.now().toString()))
        val edit=prefs.edit().putString("stat39-journal",StatisticalEdition.encode(recorded)).putBoolean("stat39-migrated",true).putString("stat38-last-context",t.end.toString())
        if(latest!=null)edit.putString("stat37-last-evaluation",StatisticalEdition.journalText(listOf(latest)))
        check(edit.commit()){ "Jurnalul nu a putut fi salvat" }
        statisticalKey=key;statisticalTable=t;statisticalResults=results
    }
    private fun statJournal()=StatisticalEdition.decode(prefs.getString("stat39-journal","").orEmpty())
    @Volatile private var statTestBusy=false
    @Volatile private var statTestStatus=""
    private var statTestReport=""
    private fun statExport(name:String,content:String){exportCsv=content;startActivityForResult(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply{type="text/plain";addCategory(android.content.Intent.CATEGORY_OPENABLE);putExtra(android.content.Intent.EXTRA_TITLE,name)},703)}
    private fun statEvaluation(parent:LinearLayout){
        val box=card(parent,"Jurnal permanent · clasament",uiGreen)
        val journal=statJournal();val live=journal.filter{it.version=="3.9"};val ranks=StatisticalEdition.ranking(live)
        uiText(box,"${live.count{it.evaluated!=null}} extrageri evaluate · ${live.count{it.evaluated==null}} în așteptare. Prima selecție salvată pe dată de context și versiune rămâne fixă. Seturile vechi 3.8 sunt arhivate separat.",uiMuted,12f)
        for(a in ranks)uiText(box,"A${a.id} · 3+ ${a.three}/${a.tickets} (${statFormat(a.rate*100)}%) · exacte ${a.hits}/${a.tickets*6} · 0–6 ${a.hist}",Color.WHITE,13f)
        uiButton(box,"Exportă jurnalul permanent"){statExport("NeuroProbability-jurnal-3.9.txt",StatisticalEdition.journalText(journal))}
        val t=card(parent,"Test retrospectiv · fără antrenament",uiBlue)
        uiText(t,"Ultimele 1–100 de extrageri evaluate cronologic. Fiecare folosește doar cele ${statWindow()} anterioare; profilurile actuale rămân fixe. Rezultatele nu intră în jurnalul prospectiv.",uiMuted,12f)
        val n=EditText(this).apply{inputType=android.text.InputType.TYPE_CLASS_NUMBER;setText("50")};t.addView(n)
        uiText(t,statTestStatus,uiAmber,12f)
        uiButton(t,if(statTestBusy)"Test în curs" else "START · test retrospectiv"){if(!statTestBusy){val count=n.text.toString().toIntOrNull();val w=statWindow();val rows=archive.draws.toList();val agents=statisticalAgents();if(count==null||count !in 1..100||rows.size<w+count){Toast.makeText(this,"Alege 1–100 runde și verifică arhiva",Toast.LENGTH_LONG).show()}else{statTestBusy=true;statTestStatus="Calcul: 0/$count";showTab();Thread{try{val report=StatisticalEdition.backtest(rows,w,count,agents){i,total->statTestStatus="Calcul: $i/$total"};val result=report.report();runOnUiThread{statTestReport=result;prefs.edit().putString("stat39-last-test",result).apply();statTestStatus="Finalizat · $count runde";statTestBusy=false;if(tab in listOf(13,18))showTab()}}catch(e:Exception){runOnUiThread{statTestStatus="Eroare: ${e.message}";statTestBusy=false;if(tab in listOf(13,18))showTab()}}}.start()}}}
        if(statTestReport.isEmpty())statTestReport=prefs.getString("stat39-last-test", "").orEmpty()
        if(statTestReport.isNotEmpty()){uiText(t,statTestReport.substringBefore("DETALII RETROSPECTIVE"),uiMuted,12f);uiButton(t,"Exportă testul retrospectiv TXT"){statExport("NeuroProbability-retrospectiv-3.9.txt",statTestReport)}}
    }

    private fun statTable(parent:LinearLayout,t:StatisticalEdition.Table,full:Boolean){
        val box=card(parent,"Tablou comun · ${t.window} extrageri",uiGreen)
        uiText(box,"${t.start} → ${t.end}\n${t.window*6} apariții principale · ${t.window*15} perechi · ${t.window*20} tripleți",uiMuted,13f)
        for(cat in StatisticalEdition.categories.reversed()){val ns=t.stats.values.filter{it.category==cat}.sortedByDescending{it.counts.last()};uiText(box,"${tempLabel(cat)} (${ns.size})",tempColor(cat),14f,true);uiText(box,ns.joinToString(" · "){"${it.number} (${it.counts.last()})"}.ifEmpty{"—"},tempColor(cat),12f)}
        uiText(box,"Structuri termice · fereastră fixă 25 (primele 25 = context; distinct de topul 50/100)",uiBlue,13f,true)
        t.topCompositions().take(if(full)30 else 3).forEach{(v,n)->uiText(box,"${StatisticalEdition.describeComposition(v)} : $n/${t.thermalSamples}",uiMuted,12f)}
        if(full){uiText(box,"Număr | ${t.activeWindows.joinToString(" / ")} | absență | categorie",uiBlue,13f,true)
            t.stats.values.sortedByDescending{it.counts.last()}.forEach{s->val e=t.gapEvidence(s.number);val interval=t.interval(s.number);uiText(box,"${s.number} | ${s.counts.joinToString(" / ")} | ${if(s.gapKnown)s.gap.toString() else "≥${s.gap}"} | ${s.category} · ${statFormat(s.observedPercent)}%\nReveniri după absență ${e.bin}: ${statRate(e.own)} · grup ${statRate(e.pooled)}\nIntervale complete: ${interval.count} · medie absențe ${interval.mean?.let{statFormat(it)}?:"—"} · mediană ${interval.median?.let{statFormat(it)}?:"—"} · maxim ${interval.max?:"—"}",tempColor(s.category),12f)}
            uiText(box,"Perechi · top 20",uiBlue,14f,true);t.topPairs().take(20).forEach{uiText(box,"${it.numbers.joinToString(" – ")} : ${it.count}/${t.window}",uiMuted,12f)}
            uiText(box,"Tripleți · top 20",uiBlue,14f,true);t.topTriples().take(20).forEach{uiText(box,"${it.numbers.joinToString(" – ")} : ${it.count}/${t.window}",uiMuted,12f)}
            for((name,d) in t.distributions()){uiText(box,name,uiBlue,13f,true);uiText(box,d.entries.joinToString(" · "){"${it.key}: ${it.value}"},uiMuted,12f)}
            uiText(box,"Absența nu obligă un număr să reapară. Ratele de revenire sunt observații din fereastra selectată; la eșantioane mici contribuția este regularizată către referința 6/49.",uiMuted,12f)
        }else uiButton(box,"Deschide tabelul complet"){go(19)}
    }
    private fun statisticalPage(){
        val c=card(panel,"Lotto 6/49 · Statistical Edition 3.9",uiGreen)
        uiText(c,"Sursa locală: ${archive.draws.lastOrNull()?.date?:"—"} · ${archive.draws.size} extrageri disponibile",uiMuted,13f)
        uiText(c,"Selectează fereastra statistică comună",Color.WHITE,14f,true)
        val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL};c.addView(row)
        for(n in listOf(50,100)){row.addView(Button(this).apply{text=if(statWindow()==n)"✓ $n extrageri" else "$n extrageri";setAllCaps(false);setOnClickListener{prefs.edit().putInt("stat38-window",n).apply();statisticalKey=null;showTab()}},LinearLayout.LayoutParams(0,-2,1f))}
        uiButton(c,if(syncing)"START · date locale (sincronizare în curs)" else "START · calculează pronosticurile"){prefs.edit().putBoolean("stat38-started",true).apply();statisticalKey=null;showTab();sync()}
        uiButton(c,"Laborator · TEST M50 / M100"){go(21)}
        uiButton(c,"Signal Research · TEST SEMNALE"){go(22)}
        uiButton(c,"Ultimele extrageri / adaugă rezultat"){go(2)}
        uiButton(c,"Eurojackpot · separat"){go(20)}
        if(archive.draws.size<statWindow()){uiText(c,"Sunt necesare ${statWindow()} extrageri. Disponibile ${archive.draws.size}.",uiAmber);return}
        val local=StatisticalEdition.select(archive.draws,statWindow());uiText(c,"Context selectat: ${local.first().date} → ${local.last().date}",Color.WHITE,14f,true)
        uiText(c,"${statisticalAgents().size} agenți independenți · ${statisticalAgents().size*2} seturi. Fără antrenament sau comunicare.",uiMuted,13f)
        if(!statStarted()){uiText(c,"Apasă START pentru a calcula și salva pronosticurile. Tabloul poate fi consultat separat.",uiAmber);uiButton(c,"Tablou statistic"){go(19)};return}
        try{statisticalRefresh(archive.draws)}catch(e:Exception){uiText(c,"Eroare statistică: ${e.message}",uiRed);return}
        val t=checkNotNull(statisticalTable);val agents=statisticalResults
        val log=card(panel,"Jurnal de calcul",uiGreen)
        uiText(log,"SISTEM · Arhiva locală verificată structural: ${t.window} extrageri, ${t.start} → ${t.end}. Ultima sincronizare: ${localTime(prefs.getString("success-LOTTO",null))}. ${prefs.getString("status-LOTTO", "")}",uiMuted,13f)
        prefs.getString("stat38-new-draws",null)?.let{uiText(log,"ARHIVĂ · $it",uiGreen,13f)}
        prefs.getString("stat37-last-evaluation",null)?.let{uiText(log,"EVALUARE · Rezultatul nou comparat cu seturile salvate anterior:\n$it",uiAmber,13f)}
        uiText(log,"STATISTICĂ · Recalculat tabloul comun: frecvențe, temperaturi, absențe, perechi, tripleți și structuri. Superzahl exclus.",uiGreen,13f)
        val labels=listOf("Frecvență peste/sub medie","Recent peste/sub medie proprie","Absență ≥8 / sub 8")
        for(i in labels.indices)uiText(log,"${labels[i]} · ${statRate(t.featureEvidence(i,true))} / ${statRate(t.featureEvidence(i,false))}",uiMuted,12f)
        statEvaluation(panel)
        val saved=statJournal().firstOrNull{it.context==t.end&&it.version=="3.9"}
        if(saved!=null&&saved.sets!=StatisticalEdition.capture(t,agents,"").sets)uiText(panel,"Atenție: configurația curentă este o previzualizare. Prima selecție salvată pentru ${t.end} rămâne cea evaluată în jurnal.",uiAmber,13f)
        statTable(panel,t,false)
        for(a in agents){val box=card(panel,"A${a.agent.id} · ${a.agent.label}",uiBlue)
            uiText(box,"Am comparat ${a.candidates} combinații candidate din același tablou. Ponderi efective F / recent / absență / grupuri / structură: ${a.effective.values().joinToString(" / "){statFormat(it)}}",uiMuted,13f)
            for((i,b) in a.tickets.withIndex()){uiText(box,"Pronostic ${i+1} · scor intern ${statFormat(b.score)}",uiBlue,14f,true);chips(box,b.numbers,Color.WHITE)
                for((j,n) in b.numbers.withIndex()){val s=t.stats.getValue(n);val e=t.gapEvidence(n);uiText(box,"$n · ${s.category} · ${s.counts.last()}/${t.window} (${statFormat(s.observedPercent)}%) · absent ${if(s.gapKnown)s.gap.toString() else "≥${s.gap}"} · reveniri ${statRate(e.own)} · categorie la 25: ${t.structureCategory(n)} · scor numeric brut ${statFormat(b.contributions[j])}",tempColor(s.category),12f)}
                val s=b.shape;uiText(box,"Structură la 25 extrageri: ${StatisticalEdition.describeComposition(s.temperatures)} · observat ${b.shapeCounts[0]}/${t.thermalSamples}\nImpare ${s.odd} / pare ${6-s.odd} · 1–24: ${s.low} · sumă ${s.sum} · consecutive ${s.consecutive} · repetate ${s.repeated}\nCompatibilitate descriptivă ${statFormat(b.compatibility)}/100 (nu șansă de câștig)",uiMuted,12f)}
        }
        val final=card(panel,"Rezultat · ${agents.size*2} seturi calculate",uiGreen);for(a in agents)a.tickets.forEachIndexed{i,b->uiText(final,"A${a.agent.id}.${i+1} · ${b.numbers.joinToString(" – ")}",Color.WHITE,14f,true)}
        uiText(final,"Frecvențele și revenirile sunt descriptive. Fiecare număr are aceeași probabilitate teoretică 6/49 = 12,24% la o extragere echitabilă. Nu există un număr obligat să iasă.",uiMuted,12f)
        uiButton(final,"Exportă jurnalul TXT"){exportCsv=buildString{appendLine("Statistical Edition 3.9 · ${t.start} – ${t.end} · ${t.window} extrageri");appendLine("Extrageri principale folosite:");t.draws.forEach{d->appendLine("${d.date}: ${d.numbers.sorted().joinToString()}")};t.topCompositions().forEach{(v,n)->appendLine("Structură la 25 ${StatisticalEdition.describeComposition(v)}: $n/${t.thermalSamples}")};t.distributions().forEach{(name,d)->appendLine("$name: $d")};t.stats.values.forEach{s->appendLine("${s.number} ${s.counts} ${s.category} absență ${s.gap} reveniri ${statRate(t.gapEvidence(s.number).own)} intervale ${t.interval(s.number)}")};t.topPairs().forEach{appendLine("Pereche ${it.numbers}: ${it.count}")};t.topTriples().forEach{appendLine("Triplet ${it.numbers}: ${it.count}")};agents.forEach{a->appendLine("A${a.agent.id} ${a.effective.values()} candidați ${a.candidates}");a.tickets.forEach{appendLine("${it.numbers} ${it.shape} scor=${it.score} contribuții=${it.contributions}")}};appendLine(StatisticalEdition.journalText(statJournal()))};startActivityForResult(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply{type="text/plain";addCategory(android.content.Intent.CATEGORY_OPENABLE);putExtra(android.content.Intent.EXTRA_TITLE,"NeuroProbability-statistic-${t.end}.txt")},703)}
    }
    private companion object {
        @Volatile var dualBusy=false
        @Volatile var dualCancel=false
        @Volatile var dualExportBusy=false
        @Volatile var dualStatus=""
        @Volatile var dualProgress=""
        @Volatile var signalBusy=false
        @Volatile var signalCancel=false
        @Volatile var signalExportBusy=false
        @Volatile var signalStatus=""
    }
    private fun dualFile()=AtomicFile(java.io.File(filesDir,"dual-lab-v40.json"))
    private fun dualLabPage(){
        val c=card(panel,"Laborator 4.0 · M50 vs M100",uiBlue)
        uiText(c,"Test separat · arhiva locală Lotto 6/49. 6 + 6 agenți, profiluri implicite V3.9 fixe, două seturi fiecare. Primele 100 de extrageri sunt context; următoarele sunt evaluate cronologic. Nu modifică motorul principal.",uiMuted,13f)
        uiText(c,"${archive.draws.size} extrageri disponibile · ultima ${archive.draws.lastOrNull()?.date?:"—"}",Color.WHITE,13f)
        val choices=DualStatisticalLab.totals
        val size=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,choices.map{"$it extrageri · ${it-100} runde"});setSelection(choices.indexOf(prefs.getInt("dual40-total",200)).coerceAtLeast(0));isEnabled=!dualBusy};c.addView(size)
        uiText(c,"Data finală (opțional) · AAAA-LL-ZZ · gol = ultima din arhivă",uiMuted,12f)
        val end=EditText(this).apply{setSingleLine(true);hint="AAAA-LL-ZZ";setText(prefs.getString("dual40-end", ""));isEnabled=!dualBusy};c.addView(end)
        if(!dualBusy&&!dualExportBusy)uiButton(c,"START TEST · ambele ferestre"){
            try{require(!dualBusy&&!dualExportBusy){"Operație în curs"};val total=choices[size.selectedItemPosition];val endText=end.text.toString().trim();val cutoff=endText.takeIf{it.isNotEmpty()}?.let{java.time.LocalDate.parse(it)};val rows=DualStatisticalLab.select(archive.draws,total,cutoff);val source=archive.url
                prefs.edit().putInt("dual40-total",total).putString("dual40-end",endText).apply();dualBusy=true;dualCancel=false;dualStatus="Calcul: 0/${total-100}";dualProgress="";showTab()
                Thread{val f=dualFile();var stream:java.io.FileOutputStream?=null;try{val output=f.startWrite();stream=output;val writer=output.bufferedWriter(Charsets.UTF_8);val result=DualStatisticalLab.run(rows,total,cutoff,writer,source,progress={done,all,summary->runOnUiThread{dualStatus="Calcul: $done/$all";dualProgress=summary;if(tab==21&&!isFinishing&&!isDestroyed)showTab()}},cancel={dualCancel});writer.flush();f.finishWrite(output);stream=null
                    val title="${result.start} – ${result.end} · ${result.rounds} runde";prefs.edit().putString("dual40-summary",title+"\n"+result.summary).putString("dual40-name","NeuroProbability-dual-${total}-${result.end}.json").apply();runOnUiThread{dualBusy=false;dualStatus="Finalizat · JSON salvat local";dualProgress="";if(tab==21&&!isFinishing&&!isDestroyed)showTab()}
                }catch(e:Exception){stream?.let{f.failWrite(it)};runOnUiThread{dualBusy=false;dualStatus="Test întrerupt: ${e.message}";dualProgress="";if(tab==21&&!isFinishing&&!isDestroyed)showTab()}}}.start()
            }catch(e:Exception){Toast.makeText(this,"Laborator: ${e.message}",Toast.LENGTH_LONG).show()}
        }else if(dualBusy){uiButton(c,"OPREȘTE TESTUL"){dualCancel=true;dualStatus="Oprire solicitată";showTab()};uiButton(c,"Actualizează progresul"){showTab()}}
        uiText(c,dualStatus,uiAmber,13f,true)
        if(dualProgress.isNotEmpty())uiText(c,dualProgress,Color.WHITE,13f)
        val saved=prefs.getString("dual40-summary",null)
        if(!dualBusy&&!dualExportBusy&&dualFile().baseFile.exists()){
            uiButton(c,"EXPORTĂ RAPORT COMPLET · JSON"){startActivityForResult(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply{type="application/json";addCategory(android.content.Intent.CATEGORY_OPENABLE);putExtra(android.content.Intent.EXTRA_TITLE,prefs.getString("dual40-name","NeuroProbability-dual-4.0.json"))},707)}
            uiButton(c,"EXPORTĂ JSON comprimat · ZIP"){startActivityForResult(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply{type="application/zip";addCategory(android.content.Intent.CATEGORY_OPENABLE);putExtra(android.content.Intent.EXTRA_TITLE,prefs.getString("dual40-name","NeuroProbability-dual-4.0.json")!!.removeSuffix(".json")+".zip")},708)}
            uiText(c,"Raport local: ${dualFile().baseFile.length()/1024} KiB · exportă înainte de un test nou.",uiMuted,12f)
            if(saved!=null)uiText(c,saved,Color.WHITE,13f)
        }
        uiText(c,"JSON: extrageri sursă, ambele tablouri complete la fiecare rundă, pronosticuri, scoruri, ponderi, rezultate, control comun și clasamente cumulative / pe blocuri 10, 25, 50, 100. Nu este dovadă de avantaj predictiv.",uiMuted,12f)
    }
    private fun signalFile()=AtomicFile(java.io.File(filesDir,"signal-lab-v42.json"))
    private fun signalResearchPage(){
        val c=card(panel,"Signal Research 4.2 · fără agenți",uiBlue)
        uiText(c,"Teste deterministe pe arhiva Lotto. Descoperire: primele 60%; validare: ultimele 40%, în două blocuri. Corecție pentru ipoteze multiple; fără seed-uri, fără pronosticuri, fără modificarea motorului principal.",uiMuted,13f)
        uiText(c,"${archive.draws.size} extrageri disponibile · ultima ${archive.draws.lastOrNull()?.date?:"—"}",Color.WHITE,13f)
        val choices=SignalResearch.totals
        val size=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,choices.map{if(it==0)"Toată arhiva" else "$it extrageri"});setSelection(choices.indexOf(prefs.getInt("signal42-total",500)).coerceAtLeast(0));isEnabled=!signalBusy&&!signalExportBusy};c.addView(size)
        uiText(c,"Data finală opțională · AAAA-LL-ZZ · gol = ultima din arhivă",uiMuted,12f)
        val end=EditText(this).apply{setSingleLine(true);hint="AAAA-LL-ZZ";setText(prefs.getString("signal42-end",""));isEnabled=!signalBusy&&!signalExportBusy};c.addView(end)
        if(!signalBusy&&!signalExportBusy)uiButton(c,"START · Signal Research"){
            try{val total=choices[size.selectedItemPosition];val endText=end.text.toString().trim();val cutoff=endText.takeIf{it.isNotEmpty()}?.let{java.time.LocalDate.parse(it)};val rows=SignalResearch.select(archive.draws,total,cutoff);val source=archive.url
                prefs.edit().putInt("signal42-total",total).putString("signal42-end",endText).apply();signalBusy=true;signalCancel=false;signalStatus="Calcul: 0/${rows.size}";showTab()
                Thread{val f=signalFile();var stream:java.io.FileOutputStream?=null;try{val output=f.startWrite();stream=output;val writer=output.bufferedWriter(Charsets.UTF_8);val result=SignalResearch.run(rows,total,cutoff,writer,source,progress={done,all->runOnUiThread{signalStatus="Calcul: $done/$all";if(tab==22&&!isFinishing&&!isDestroyed)showTab()}},cancel={signalCancel});writer.flush();f.finishWrite(output);stream=null
                    prefs.edit().putString("signal42-summary",result.summary).putString("signal42-name","NeuroProbability-signal-${result.count}-${result.end}.json").apply();runOnUiThread{signalBusy=false;signalStatus="Finalizat · JSON salvat local";if(tab==22&&!isFinishing&&!isDestroyed)showTab()}
                }catch(e:Exception){stream?.let{f.failWrite(it)};runOnUiThread{signalBusy=false;signalStatus="Test întrerupt: ${e.message}";if(tab==22&&!isFinishing&&!isDestroyed)showTab()}}}.start()
            }catch(e:Exception){Toast.makeText(this,"Signal Research: ${e.message}",Toast.LENGTH_LONG).show()}
        }else if(signalBusy){uiButton(c,"OPREȘTE TESTUL"){signalCancel=true;signalStatus="Oprire solicitată";showTab()};uiButton(c,"Actualizează progresul"){showTab()}}
        uiText(c,signalStatus,uiAmber,13f,true)
        if(!signalBusy&&!signalExportBusy&&signalFile().baseFile.exists()){
            for(compressed in listOf(false,true)){uiButton(c,if(compressed)"EXPORTĂ JSON comprimat · ZIP" else "EXPORTĂ RAPORT COMPLET · JSON"){startActivityForResult(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply{type=if(compressed)"application/zip" else "application/json";addCategory(android.content.Intent.CATEGORY_OPENABLE);val name=prefs.getString("signal42-name","NeuroProbability-signal-4.2.json")!!;putExtra(android.content.Intent.EXTRA_TITLE,if(compressed)name.removeSuffix(".json")+".zip" else name)},if(compressed)710 else 709)}}
            uiText(c,prefs.getString("signal42-summary","").orEmpty(),Color.WHITE,13f)
            uiText(c,"Raport local: ${signalFile().baseFile.length()/1024} KiB · exportă înainte de alt test.",uiMuted,12f)
        }
        uiText(c,"T1 frecvențe · T2 absențe · T3 dependențe între extrageri · T4 laguri · T5 tranziții structurale · T6 zile. Ferestrele fără istoric suficient nu sunt validate. Rezultatele sunt retrospective.",uiMuted,12f)
    }
    private fun signalExport(requestCode:Int,resultCode:Int,data:android.content.Intent?){
        if(resultCode!=RESULT_OK)return
        try{require(!signalBusy&&!signalExportBusy){"Operație în curs"};val uri=data?.data?:error("Fișier indisponibil");signalExportBusy=true;signalStatus="Export în curs";showTab()
            Thread{val result=runCatching{contentResolver.openOutputStream(uri)?.use{out->if(requestCode==710){java.util.zip.ZipOutputStream(out).use{zip->zip.putNextEntry(java.util.zip.ZipEntry(prefs.getString("signal42-name","NeuroProbability-signal-4.2.json")!!));signalFile().openRead().use{it.copyTo(zip)};zip.closeEntry()}}else signalFile().openRead().use{it.copyTo(out)}}?:error("Export indisponibil")};runOnUiThread{signalExportBusy=false;signalStatus=if(result.isSuccess)"Raport exportat" else "Export: ${result.exceptionOrNull()?.message}";if(tab==22&&!isFinishing&&!isDestroyed)showTab()}}.start()
        }catch(e:Exception){Toast.makeText(this,"Export: ${e.message}",Toast.LENGTH_LONG).show()}
    }
    private fun statisticalSettings(){
        val c=card(panel,"Setări statistice",uiGreen);uiText(c,"${statisticalAgents().size} agenți × 2 seturi. Pentru 10 pronosticuri selectează 5 agenți; 6 rămâne opțiunea implicită.",uiMuted,13f)
        val n=EditText(this).apply{inputType=android.text.InputType.TYPE_CLASS_NUMBER;setText(statisticalAgents().size.toString())};c.addView(n);uiButton(c,"Salvează numărul agenților (5–50)"){val v=n.text.toString().toIntOrNull();if(v!=null&&v in 5..StatisticalEdition.MAX_AGENTS){prefs.edit().putInt("stat37-agents",v).apply();statisticalKey=null;showTab()}else Toast.makeText(this,"Valoare între 5 și 50",Toast.LENGTH_SHORT).show()}
        for(a in statisticalAgents()){val box=card(panel,"A${a.id} · ${a.label}");uiText(box,a.weights.values().joinToString(" / "),uiMuted,13f);uiButton(box,"Editează ponderile"){val form=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(8),dp(16),dp(8))};val names=listOf("Frecvență","Recent","Absență","Perechi/tripleți","Structură");val fields=names.mapIndexed{j,name->uiText(form,name,Color.WHITE,13f);EditText(this).apply{inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED;setText(a.weights.values()[j].toString());form.addView(this)}};android.app.AlertDialog.Builder(this).setTitle("Ponderi individuale −3…3").setView(form).setNegativeButton("Anulează",null).setPositiveButton("Salvează"){_,_->try{val w=StatisticalEdition.Weights.from(fields.map{it.text.toString().replace(',','.').toDouble()});prefs.edit().putString("stat37-weights-${a.id}",w.values().joinToString(",")).apply();statisticalKey=null;showTab()}catch(e:Exception){Toast.makeText(this,"Ponderi invalide",Toast.LENGTH_LONG).show()}}.show()}}
        vaultPanel(panel)
        uiText(panel,"Certificat APK · SHA-256:\n${signingFingerprint()}",uiMuted,11f)
    }
    private fun statisticalArchive(){
        val c=card(panel,"Extrageri Lotto 6/49",uiGreen);uiText(c,"Sursa: ${archive.url}\n${archive.draws.size} extrageri locale · ${archive.draws.lastOrNull()?.date?:"—"}",uiMuted,12f);uiButton(c,"Actualizează arhiva"){sync()}
        uiButton(c,"Introdu rezultat manual"){val form=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(8),dp(16),dp(8))};val date=EditText(this).apply{hint="AAAA-LL-ZZ";setText(java.time.LocalDate.now().toString())};val nums=EditText(this).apply{hint="6 numere principale"};val extra=EditText(this).apply{hint="Superzahl 0–9 (opțional)"};form.addView(date);form.addView(nums);form.addView(extra);android.app.AlertDialog.Builder(this).setTitle("Adaugă extragere reală").setView(form).setNegativeButton("Anulează",null).setPositiveButton("Salvează"){_,_->try{val values=nums.text.toString().trim().split(Regex("[ ,;]+")).map{it.toInt()};require(values.size==6&&values.distinct().size==6);val x=extra.text.toString().trim().let{if(it.isEmpty())emptySet() else setOf(it.toInt())};val copy=Archive(Game.LOTTO);copy.merge(archive.draws);val added=copy.merge(listOf(Draw(java.time.LocalDate.parse(date.text.toString()),values.toSet(),x)));persist(copy);archive=copy;statisticalRefresh(copy.draws);Toast.makeText(this,if(added>0)"Extragere salvată" else "Extragere deja existentă",Toast.LENGTH_LONG).show();showTab()}catch(e:Exception){Toast.makeText(this,"Date invalide: ${e.message}",Toast.LENGTH_LONG).show()}}.show()}
        val box=card(panel,"Ultimele ${statWindow()} extrageri · verificare")
        archive.draws.takeLast(statWindow()).asReversed().forEach{d->uiText(box,"${d.date} · ${d.numbers.sorted().joinToString(" – ")} | SZ ${d.extra.joinToString().ifEmpty{"—"}}",Color.WHITE,13f)}
    }
    private fun statisticalExtraPage(){val a=runCatching{readArchive(Game.EURO)}.getOrElse{Archive(Game.EURO)};val c=card(panel,"Eurojackpot · arhivă separată",uiBlue);uiText(c,"${a.draws.size} extrageri. Niciun motor de calcul activ.",uiMuted,13f);uiButton(c,"Actualizează Eurojackpot"){sync(Game.EURO)};a.draws.takeLast(20).asReversed().forEach{d->uiText(c,"${d.date} · ${d.numbers.sorted().joinToString()} | Euro ${d.extra.sorted().joinToString()}",Color.WHITE,13f)}}
    private fun statisticalTablePage(){if(archive.draws.size<statWindow()){uiText(panel,"Date insuficiente",uiAmber);return};val t=StatisticalEdition.Table(archive.draws,statWindow());statTable(panel,t,true);val c=card(panel,"Superzahl · separat",uiAmber);val counts=t.extraCounts(archive.draws);val valid=counts.sum();uiText(c,"${valid}/${t.window} rezultate disponibile · exclus din toate calculele principale",uiMuted,12f);uiText(c,(0..9).joinToString(" · "){"$it: ${counts[it]}"},uiAmber,13f)}
    private fun neuralPage(){
        val g=engine.game;val rows=archive.draws;val c=card(panel,"Neural Evolution 3.6 · ${gameName(g)}",uiBlue)
        uiText(c,if(g==Game.LOTTO)"10 fondatori principali · 1 agent Superzahl independent · 5 seturi per agent · consiliu 3+ (max. 15). Doar arhiva cronologică reală." else "Eurojackpot · motorul V3.5 păstrat separat. Nu folosește regulile noi Lotto.",uiMuted,13f)
        uiButton(c,if(g==Game.LOTTO)"Eurojackpot · secțiune separată" else "Înapoi la Lotto 6/49"){selectGame(if(g==Game.LOTTO)Game.EURO else Game.LOTTO)}
        if(neuralBusy){uiText(c,neuralStatus,uiAmber,14f,true);uiButton(c,"Oprește testul"){neuralCancel=true};return}
        val warmup=if(g==Game.LOTTO)100 else 50
        if(rows.size<=warmup){uiText(c,"Actualizează arhiva: sunt necesare minimum ${warmup+1} extrageri.",uiRed);return}
        val defaultCount=minOf(100,rows.size-warmup)
        fun input(title:String,value:String,numeric:Boolean):EditText{uiText(c,title,uiMuted,13f);return EditText(this).apply{setText(value);setTextColor(Color.WHITE);if(numeric)inputType=android.text.InputType.TYPE_CLASS_NUMBER;c.addView(this)}}
        val from=input("Prima extragere de test (AAAA-LL-ZZ)",rows[if(g==Game.LOTTO)warmup else rows.size-defaultCount].date.toString(),false)
        val count=input("Runde de test (1–500)",defaultCount.toString(),true)
        val sets=input("Seturi ale consiliului per rundă (1–50)","5",true)
        val seed=input("Sămânță reproductibilă", "2026",true)
        uiText(c,"Arhiva locală: ${rows.size} extrageri · ${rows.first().date} – ${rows.last().date}. Context inițial: până la 100 extrageri anterioare; alegerea se fixează înainte de rezultatul real. Data implicită Lotto: prima extragere după 100 de intrări de context.",uiMuted,12f)
        val repeats=input("Repetări comparație (1–5 seeds)","3",true)
        uiText(c,if(g==Game.LOTTO)"L1–L5: calibrare, ipoteze 5+10, consiliu 3+, ponderi și memorie individuală. Consiliul se reevaluează după fiecare rundă. Rapoartele includ histograma 0–6 și ponderile." else "Motorul Eurojackpot precedent este păstrat pentru revenire.",uiMuted,12f)
        val trainingFile=java.io.File(filesDir,"neural-v36-training-LOTTO.bin")
        fun launchNeural(compare:Boolean,windows:Boolean=false,resume:Boolean=false){try{
            require(!training&&!syncing&&!running&&!neuralBusy){"Oprește activitatea V3.0 înainte de test"};val d=if(resume)rows[warmup].date else java.time.LocalDate.parse(from.text.toString());val n=count.text.toString().toInt();val k=if(resume)5 else sets.text.toString().toInt();val sd=if(resume)2026 else seed.text.toString().toInt();val reps=if(compare)repeats.text.toString().toInt() else 1;require(n in 1..500&&k in 1..50&&reps in 1..5&&sd<=Int.MAX_VALUE-reps)
            neuralBusy=true;neuralCancel=false;neuralStatus="Pornire…";showTab()
            Thread{val result=runCatching{
                val stop={neuralCancel||isFinishing||isDestroyed}
                val update:(Int,Int)->Unit={done,total->if(done==1||done%5==0||done==total)runOnUiThread{neuralStatus="Runde motor $done / $total";if(tab==17&&!isFinishing&&!isDestroyed)showTab()}}
                val experiment=if(windows)NeuralEvolution.compare(g,rows,d,n,k,sd,reps,stop,update,if(g==Game.LOTTO)NeuralEvolution.lottoWindows else NeuralEvolution.windowModes) else if(compare)NeuralEvolution.compare(g,rows,d,n,k,sd,reps,stop,update,if(g==Game.LOTTO)NeuralEvolution.lottoModes else NeuralEvolution.modes) else {
                    val r=if(resume){require(g==Game.LOTTO&&trainingFile.length() in 1L..64L*1024*1024){"Stare Lotto indisponibilă sau prea mare"};val previous=java.io.ObjectInputStream(AtomicFile(trainingFile).openRead()).use{it.readObject() as NeuralEvolution.Report};NeuralEvolution.resumeLotto(rows,previous,n,stop,update)}else NeuralEvolution.run(g,rows,d,n,k,sd,stop,update);val hist=(0..g.drawn).map{h->r.rounds.sumOf{it.histogram[h]}};val rh=(0..g.drawn).map{h->r.rounds.sumOf{it.randomHistogram[h]}};val summary="Neural Evolution 3.6 · $g · ${r.rounds.first().date} – ${r.rounds.last().date}\nContext ${r.contextStart} – ${r.contextEnd} · ${if(resume)"seed păstrat" else "seed $sd"} · ${r.limit} seturi · ${r.mode}\nRunde cumulate ${r.cumulativeRounds} (raportul: lotul curent)\nExacte ${r.rounds.sumOf{it.hits}}/${n*r.limit*g.drawn} · aleatoriu ${r.rounds.sumOf{it.randomHits}} · extra ${r.rounds.sumOf{it.extraHits}}/${r.rounds.sumOf{it.randomExtra}} · distanță ${r.rounds.map{it.distance}.average()} · agenți ${r.rounds.last().population}\nSeturi 0–${g.drawn}: $hist · control $rh\n${r.extraAudit}"
                    NeuralEvolution.Comparison(summary,summary+"\n\n"+r.rounds.joinToString("\n"){x->"${x.date} | consiliu ${x.council.joinToString()} | exacte ${x.hits} | populație ${x.metrics.allHits} | aleatoriu ${x.randomHits} | extra ${x.extraHits}/${x.randomExtra} | distanță ${x.distance}/${x.randomDistance} | agenți ${x.population} | nașteri ${x.born.joinToString()} | retrageri ${x.retired.joinToString()} | corecții ${x.adopted} | transferuri ${x.metrics.accepted}/${x.metrics.rejected} | hist ${x.histogram} | hist control ${x.randomHistogram} | ponderi ${x.councilWeights} | următorul consiliu ${x.nextCouncil} | ferestre ${x.windowCounts}"}+"\n\nTABLOURI ÎNAINTE DE ULTIMA EXTRAGERE\n"+r.lastStats+"\n\nSTARE AGENȚI · audit\n"+r.checkpoint,r)
                }
                check(!stop()){ "Test întrerupt" };val folder=java.io.File(filesDir,"neural-reports");check(folder.isDirectory||folder.mkdirs()){ "Director rapoarte indisponibil" };val name="${g}-${System.currentTimeMillis()}-${java.util.UUID.randomUUID()}.txt";val file=AtomicFile(java.io.File(folder,name));val out=file.startWrite();try{out.write(experiment.detail.toByteArray(Charsets.UTF_8));file.finishWrite(out)}catch(e:Exception){file.failWrite(out);throw e};fun writeReport(target:java.io.File){val snap=AtomicFile(target);val stream=snap.startWrite();try{val obj=java.io.ObjectOutputStream(stream);obj.writeObject(experiment.daily);obj.flush();snap.finishWrite(stream)}catch(e:Exception){snap.failWrite(stream);throw e}}
                if(g==Game.LOTTO&&!compare&&experiment.daily.resumeState.isNotEmpty()){writeReport(trainingFile);prefs.edit().putString("neural-v36-training-date",experiment.daily.rounds.last().date.toString()).putInt("neural-v36-training-rounds",experiment.daily.cumulativeRounds).apply()}
                writeReport(java.io.File(filesDir,"neural-v36-$g.bin"));experiment
            };runOnUiThread{neuralBusy=false;result.onSuccess{neuralReports[g]=it.daily;neuralStatus="Test complet · raport salvat local"}.onFailure{neuralStatus=it.message?:"Test eșuat"};if(!isFinishing&&!isDestroyed&&tab==17)showTab()}}.start()
        }catch(e:Exception){Toast.makeText(this,e.message?:"Parametri incorecți",Toast.LENGTH_LONG).show()}}
        uiButton(c,if(g==Game.LOTTO)"START · antrenament nou L5 / date reale" else "START · test cronologic Euro V3.5"){
            if(g==Game.LOTTO&&trainingFile.isFile)android.app.AlertDialog.Builder(this).setTitle("Antrenament nou?").setMessage("Pornește 10 fondatori noi și, la finalizarea cu succes, înlocuiește starea de continuare. Rapoartele anterioare rămân.").setNegativeButton("Anulează",null).setPositiveButton("Pornește"){_,_->launchNeural(false)}.show() else launchNeural(false)
        }
        if(g==Game.LOTTO&&trainingFile.isFile){val lastDate=prefs.getString("neural-v36-training-date",null);val left=lastDate?.let{date->rows.count{it.date.toString()>date}};uiText(c,"Stare continuabilă: ${lastDate?:"dată salvată"} · ${prefs.getInt("neural-v36-training-rounds",0)} runde cumulate · ${left?:"?"} extrageri ulterioare disponibile. Continuarea folosește doar câmpul Runde, păstrând seed-ul și seturile.",uiGreen,13f)
            uiButton(c,"CONTINUĂ · aceeași populație / următoarele extrageri"){launchNeural(false,resume=true)}}
        uiButton(c,if(g==Game.LOTTO)"Compară L1–L5 · motor Lotto" else "Compară M1–M9 · motor Euro precedent"){launchNeural(true)}
        uiText(c,"Ferestre comparabile: 50/50, 50/100, 100/100 (același motor). Minimum 100 extrageri înainte de prima rundă de test. Numărul rundelor este independent.",uiMuted,12f)
        uiButton(c,"Compară ferestrele 50/50 · 50/100 · 100/100"){launchNeural(true,windows=true)}
        val saved=java.io.File(filesDir,"neural-reports").listFiles()?.filter{it.isFile&&it.name.startsWith("$g-")&&it.name.endsWith(".txt")}?.sortedByDescending{it.lastModified()}?:emptyList()
        if(saved.isNotEmpty()){
            val box=card(panel,"Rapoarte salvate · ${saved.size}",uiGreen)
            val newest=saved.first();uiText(box,runCatching{newest.readText().substringBefore("\nJURNAL CRONOLOGIC\n").substringBefore("\n\n")}.getOrElse{"Raport indisponibil"},Color.WHITE,13f)
            uiButton(box,"Alege și exportă un raport"){android.app.AlertDialog.Builder(this).setTitle("Rapoarte ${gameName(g)}").setItems(saved.map{dateTime(it.lastModified())+" · "+runCatching{it.bufferedReader().use{r->r.readLine()}}.getOrDefault(it.name)}.toTypedArray()){_,which->try{exportCsv=saved[which].readText();startActivityForResult(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply{type="text/plain";addCategory(android.content.Intent.CATEGORY_OPENABLE);putExtra(android.content.Intent.EXTRA_TITLE,"NeuroProbability-"+saved[which].name)},703)}catch(e:Exception){Toast.makeText(this,e.message?:"Export eșuat",Toast.LENGTH_LONG).show()}}.show()}
            uiText(box,"Raportul text rămâne după închidere; exportă-l pentru a-l păstra și după dezinstalare. Graficul detaliat: prima inițializare a ultimei configurații sau ultimul test simplu.",uiMuted,12f)
        }
        if(neuralStatus.isNotEmpty())uiText(c,neuralStatus,uiAmber,13f)
        val report=neuralReports[g]?:runCatching{val f=java.io.File(filesDir,"neural-v36-$g.bin");if(!f.isFile||f.length()>64L*1024*1024)null else java.io.ObjectInputStream(AtomicFile(f).openRead()).use{(it.readObject() as NeuralEvolution.Report).also{r->require(r.game==g&&r.rounds.isNotEmpty());neuralReports[g]=r}}}.getOrNull()?:return;val rr=report.rounds;val last=rr.last();val total=rr.size*report.limit*g.drawn
        val result=card(panel,if(report.synthetic)"Control sintetic pozitiv · NU extrageri reale" else "Rezultat · ${rr.first().date} – ${last.date}",uiGreen)
        uiText(result,"${report.mode} · ${report.cumulativeRounds} runde cumulate (graficul: lotul curent)",uiMuted,13f,true)
        uiText(result,"Context: ${report.contextStart} – ${report.contextEnd}\nAgenți activi: ${last.population} · născuți ${rr.sumOf{it.born.size}} · retrași ${rr.sumOf{it.retired.size}}\nComunicări ${rr.sumOf{it.messages}} · corecții adoptate ${rr.sumOf{it.adopted}}\nReușite principale ${rr.sumOf{it.hits}}/$total vs aleatoriu ${rr.sumOf{it.randomHits}}/$total\nExtra (reguli eligibile): ${rr.sumOf{it.extraHits}} vs ${rr.sumOf{it.randomExtra}}\nDistanță medie: ${"%.2f".format(rr.map{it.distance}.average())} vs aleatoriu ${"%.2f".format(rr.map{it.randomDistance}.average())}",Color.WHITE,14f)
        if(g==Game.LOTTO){val h=(0..6).map{n->rr.sumOf{it.histogram[n]}};val rh=(0..6).map{n->rr.sumOf{it.randomHistogram[n]}}
            val histBox=card(panel,"Seturi cu 0–6 reușite · consiliu / control",uiGreen)
            uiText(histBox,(0..6).joinToString("\n"){n->"$n corecte: ${h[n]} / ${rh[n]}"}+"\n3+: ${h.drop(3).sum()} / ${rh.drop(3).sum()} · total seturi ${h.sum()}\nReferință teoretică 3+: ${"%.2f".format(100*NeuralEvolution.threePlusProbability())}%",Color.WHITE,14f)
            val councilBox=card(panel,"Consiliu pentru următoarea rundă",uiBlue)
            uiText(councilBox,last.nextCouncil.entries.sortedByDescending{it.value}.joinToString("\n"){(id,w)->"A$id · ${"%.2f".format(w*100)}%"}+"\nFerestre: ${last.windowCounts}",Color.WHITE,13f)
            uiText(councilBox,"Pondere relativă a scorului; nu este probabilitate de câștig. În lipsa maturității, consiliul este provizoriu.",uiMuted,12f)
            val extraBox=card(panel,"Superzahl · agent separat",uiAmber);uiText(extraBox,report.extraAudit,Color.WHITE,13f)
            uiButton(councilBox,"Tablouri statistice / frecvențe și topuri"){android.app.AlertDialog.Builder(this).setTitle("Statistici înainte de ultima extragere").setMessage(report.lastStats).setPositiveButton("Închide",null).show()}
        }
        val graph=object:View(this){val paint=Paint(Paint.ANTI_ALIAS_FLAG);override fun onDraw(canvas:Canvas){super.onDraw(canvas);val peak=maxOf(10,rr.maxOf{it.population});paint.color=uiMuted;paint.textSize=dp(12).toFloat();canvas.drawText("Populație · max $peak",dp(5).toFloat(),dp(16).toFloat(),paint);paint.color=uiGreen;paint.strokeWidth=dp(2).toFloat();for(i in 1 until rr.size){val x1=(i-1)*width.toFloat()/maxOf(1,rr.size-1);val x2=i*width.toFloat()/maxOf(1,rr.size-1);val y1=height-8-(height-dp(25))*rr[i-1].population.toFloat()/peak;val y2=height-8-(height-dp(25))*rr[i].population.toFloat()/peak;canvas.drawLine(x1,y1,x2,y2,paint)}}};result.addView(graph,LinearLayout.LayoutParams(-1,dp(130)))
        val blocks=rr.chunked(5)
        val diagnostic=card(panel,"Validare · intervale de 5 runde",uiBlue)
        uiText(diagnostic,"Consiliu și control populație: același număr de seturi per rundă. Media individuală folosește toate cele 5 seturi ale fiecărui agent. Verde = consiliu; albastru = populație; portocaliu = aleatoriu.",uiMuted,12f)
        fun plot(title:String,series:List<Pair<Int,List<Double>>>,floor:Double=0.0,unit:String=""){
            uiText(diagnostic,title,Color.WHITE,14f,true)
            val peak=maxOf(floor,series.flatMap{it.second}.maxOrNull()?:1.0,0.01)
            val v=object:View(this){val p=Paint(Paint.ANTI_ALIAS_FLAG);override fun onDraw(canvas:Canvas){super.onDraw(canvas)
                val left=dp(38).toFloat();val right=width-dp(8).toFloat();val top=dp(15).toFloat();val bottom=height-dp(22).toFloat()
                for(j in 0..4){val y=bottom-(bottom-top)*j/4;p.color=uiMuted;p.alpha=100;p.strokeWidth=1f;canvas.drawLine(left,y,right,y,p);p.alpha=255;p.textSize=dp(10).toFloat();canvas.drawText("%.1f".format(peak*j/4)+unit,0f,y,p)}
                for((color,values) in series){p.color=color;p.strokeWidth=dp(2).toFloat();for(i in values.indices){val x=left+(right-left)*i/maxOf(1,values.size-1);val y=bottom-(bottom-top)*(values[i]/peak).toFloat();if(i>0){val xp=left+(right-left)*(i-1)/maxOf(1,values.size-1);val yp=bottom-(bottom-top)*(values[i-1]/peak).toFloat();canvas.drawLine(xp,yp,x,y,p)};canvas.drawCircle(x,y,dp(2).toFloat(),p)}}
                p.color=uiMuted;p.textSize=dp(10).toFloat();canvas.drawText("1",left,height-dp(4).toFloat(),p);canvas.drawText("${rr.size}",right-dp(20).toFloat(),height-dp(4).toFloat(),p)
            }};diagnostic.addView(v,LinearLayout.LayoutParams(-1,dp(155)))
        }
        fun rate(b:List<NeuralEvolution.Round>,f:(NeuralEvolution.Round)->Int)=100.0*b.sumOf(f)/(b.size*report.limit*g.drawn)
        plot("Reușite exacte (%)",listOf(uiGreen to blocks.map{rate(it){r->r.hits}},uiBlue to blocks.map{rate(it){r->r.metrics.allHits}},uiAmber to blocks.map{rate(it){r->r.randomHits}},uiMuted to blocks.map{100.0*g.drawn/g.size}),20.0,"%")
        plot("Distanță absolută medie (mai mică = mai aproape)",listOf(uiGreen to blocks.map{b->b.map{it.distance}.average()},uiAmber to blocks.map{b->b.map{it.randomDistance}.average()}))
        uiText(diagnostic,"Diversitate: verde = muchii ale primului traseu; albastru = numere ale primului set. 100% = fără suprapunere, 0% = identice.",uiMuted,12f)
        plot("Diversitatea populației (%)",listOf(uiGreen to blocks.map{b->100*b.map{it.metrics.pathDiversity}.average()},uiBlue to blocks.map{b->100*b.map{it.metrics.setDiversity}.average()}),100.0,"%")
        uiText(diagnostic,"Propuneri de comunicare: ${rr.sumOf{it.messages}} · acceptate ${rr.sumOf{it.metrics.accepted}} · respinse ${rr.sumOf{it.metrics.rejected}} · seturi efectiv schimbate ${rr.sumOf{it.metrics.transferChanged}}. Variantele neterminate nu sunt acceptate automat.",Color.WHITE,13f)
        uiText(diagnostic,"Corecții ADN: ${rr.sumOf{it.metrics.correctionCompleted}} teste încheiate, ${rr.sumOf{it.adopted}} acceptate (principal la Lotto). Δ exact principal al variantelor: ${rr.sumOf{it.metrics.shadowHits}}. Δ pozitiv = variantă mai bună.",Color.WHITE,13f)
        blocks.forEachIndexed{i,b->uiText(diagnostic,"Runde ${i*5+1}–${i*5+b.size} · consiliu ${"%.1f".format(rate(b){it.hits})}% · populație ${"%.1f".format(rate(b){it.metrics.allHits})}% · individual ${"%.1f".format(100*b.map{it.metrics.populationRate}.average())}% · aleatoriu ${"%.1f".format(rate(b){it.randomHits})}%\nDistanță ${"%.2f".format(b.map{it.distance}.average())} / aleatoriu ${"%.2f".format(b.map{it.randomDistance}.average())} · Δ corecții exact ${b.sumOf{it.metrics.shadowHits}} · Δ distanță ${"%.2f".format(b.map{it.metrics.shadowDistance}.average())}\nTransferuri +${b.sumOf{it.metrics.accepted}} / −${b.sumOf{it.metrics.rejected}} · Δ exact ${b.sumOf{it.metrics.transferHits}} · Δ distanță ${"%.2f".format(b.map{it.metrics.transferDistance}.average())}",uiMuted,12f)}
        val lastCard=card(panel,if(report.synthetic)"Ultima rundă sintetică · ${last.date}" else "Ultima rundă istorică · ${last.date}",uiBlue);uiText(lastCard,"Consiliu folosit: ${last.council.joinToString{ "A$it" }} · cel mai bun set ${last.best}/${g.drawn} · Δ primul set ${last.offsets.joinToString()}",uiMuted,13f)
        last.sets.forEachIndexed{i,t->uiText(lastCard,"${i+1}. ${t.main.joinToString(" · ")} | Extra ${t.extra.joinToString(" · ")}",Color.WHITE,14f)}
        val agents=card(panel,"Agenți · identitate permanentă",uiBlue)
        report.agents.filter{!it.retired}.sortedByDescending{if(g==Game.LOTTO)it.councilScore else it.credit}.take(30).forEach{a->uiText(agents,"A${a.id} · ${a.age} runde · ${a.credit.toInt()} NC · ${a.hits}/${a.tickets*g.drawn}\nADN ${a.dna.joinToString()}${if(g==Game.LOTTO)" | 3+: ${a.histogram.drop(3).sum()}/${a.tickets} | memorie ${a.window} (adoptări ${a.windowAdoptions})" else " | Extra ${a.extraDna.joinToString()}"}\nPărinți ${a.parents.joinToString().ifEmpty{"fondator"}} · mesaje ${a.messages} · adoptări ${a.adopted}\nTraseu ${a.path.joinToString(" → ")}",Color.WHITE,13f)}
        uiButton(agents,if(neuralDetails)"Ascunde jurnalul" else "Arată jurnalul complet"){neuralDetails=!neuralDetails;showTab()}
        if(neuralDetails){val log=card(panel,"Jurnal cronologic",uiBlue);rr.asReversed().forEach{r->uiText(log,"${r.date} · ${r.population} agenți · +${r.born.joinToString()} −${r.retired.joinToString()} · ${r.hits} vs ${r.randomHits} · mesaje ${r.messages} · adoptări ${r.adopted}",uiMuted,12f)};uiText(log,report.lastStats,uiMuted,12f)}
        uiText(panel,"Rapoartele și graficele sunt salvate local. START/CONTINUĂ Lotto salvează separat populația, ADN, ponderile, consiliul, generatorii și testele în curs. Comparațiile nu suprascriu această stare. Fără integrare Live sau copie externă a checkpoint-ului.",uiAmber,12f)
    }
    private fun showTab(){if(!::panel.isInitialized)return;panel.removeAllViews();main.visibility=View.GONE
        when(tab){2->statisticalArchive();14->statisticalSettings();19->statisticalTablePage();20->statisticalExtraPage();21->dualLabPage();22->signalResearchPage();else->statisticalPage()}
    }
    private fun prepareAutomatic(l:Lab,a:Archive){try{SyncStore.prepare(this,l,a)}catch(e:Exception){prefs.edit().putString("status-${l.game}","Live: ${e.message}").apply()}}
    private fun backupNames()=Game.values().flatMap{g->listOf("agents-${g.name}.bin","sim-extra-${g.name}.bin","draws-${g.name}.csv","lab-history-${g.name}.bin","lab-live-${g.name}.bin")}.toSet()
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:android.content.Intent?){super.onActivityResult(requestCode,resultCode,data);if(requestCode==709||requestCode==710){signalExport(requestCode,resultCode,data);return};if(requestCode==707||requestCode==708){if(resultCode==RESULT_OK){try{require(!dualBusy&&!dualExportBusy){"Operație în curs"};val uri=data?.data?:error("Fișier indisponibil");dualExportBusy=true;dualStatus="Export JSON în curs";showTab();Thread{val result=runCatching{contentResolver.openOutputStream(uri)?.use{out->if(requestCode==708){java.util.zip.ZipOutputStream(out).use{zip->zip.putNextEntry(java.util.zip.ZipEntry(prefs.getString("dual40-name","NeuroProbability-dual-4.0.json")!!));dualFile().openRead().use{it.copyTo(zip)};zip.closeEntry()}}else dualFile().openRead().use{it.copyTo(out)}}?:error("Export indisponibil")};runOnUiThread{dualExportBusy=false;dualStatus=if(result.isSuccess)"Raport JSON exportat" else "JSON: ${result.exceptionOrNull()?.message}";if(tab==21&&!isFinishing&&!isDestroyed)showTab()}}.start()}catch(e:Exception){Toast.makeText(this,"JSON: ${e.message}",Toast.LENGTH_LONG).show()}};return};if(requestCode==706){if(resultCode==RESULT_OK){try{val uri=data?.data?:error("Director indisponibil");ExternalVault.setFolder(this,uri,data.flags);showTab();findVaultCopy()}catch(e:Exception){Toast.makeText(this,"Director: ${e.message}",Toast.LENGTH_LONG).show()}};return};if(requestCode==705){restoreJson(resultCode,data);return};if(requestCode==704){try{if(resultCode==RESULT_OK){val uri=data?.data?:error("Fișier indisponibil");contentResolver.openOutputStream(uri)?.use{it.write((exportJson?:error("Export expirat")).toByteArray(Charsets.UTF_8))}?:error("Fișier indisponibil");val g=exportGame?:engine.game;val name=documentName(uri);prefs.edit().putString("ui-export-name-$g",name).putString("ui-export-time-$g",dateTime(System.currentTimeMillis())).putString("ui-export-uri-$g",uri.toString()).apply();android.app.AlertDialog.Builder(this).setTitle("Memorie JSON salvată").setMessage("Fișier: $name\nLocație Android: $uri\nData: ${dateTime(System.currentTimeMillis())}").setPositiveButton("OK",null).show();showTab()}}catch(e:Exception){logError(e);Toast.makeText(this,"JSON: ${e.message}",Toast.LENGTH_LONG).show()}finally{exportJson=null;exportGame=null};return};if(requestCode==703){try{if(resultCode==RESULT_OK){val uri=data?.data?:error("Fișier indisponibil");contentResolver.openOutputStream(uri)?.use{it.write((exportCsv?:error("Export expirat")).toByteArray(Charsets.UTF_8))}?:error("Fișier indisponibil");Toast.makeText(this,"Raport exportat",Toast.LENGTH_SHORT).show()}}catch(e:Exception){logError(e);Toast.makeText(this,"Export: ${e.message}",Toast.LENGTH_LONG).show()}finally{exportCsv=null};return};backupInProgress=false;SyncStore.foreground={g,rows->applyIncoming(g,rows)};SyncStore.stateChanged={g->if(engine.game==g){live=SyncStore.readLive(this,g);render();if(tab==5||tab==13)showTab()}};handler.removeCallbacks(autoSync);handler.postDelayed(autoSync,2000);if(resultCode!=RESULT_OK){loadArchive();loadLabs();render();showTab();return};val uri=data?.data?:return;try{if(requestCode==701){save();java.util.zip.ZipOutputStream(contentResolver.openOutputStream(uri)?:error("Fișier indisponibil")).use{z->for(name in backupNames()){val f=java.io.File(filesDir,name);if(f.exists()){z.putNextEntry(java.util.zip.ZipEntry(name));f.inputStream().use{it.copyTo(z)};z.closeEntry()}}}}else if(requestCode==702){require(!training&&!syncing);val entries=mutableMapOf<String,ByteArray>();var total=0L;java.util.zip.ZipInputStream(contentResolver.openInputStream(uri)?:error("Fișier indisponibil")).use{z->while(true){val e=z.nextEntry?:break;require(e.name in backupNames()&&!entries.containsKey(e.name));val buf=java.io.ByteArrayOutputStream();val bytes=ByteArray(8192);while(true){val n=z.read(bytes);if(n<0)break;buf.write(bytes,0,n);total+=n;require(total<=32L*1024*1024)};entries[e.name]=buf.toByteArray();z.closeEntry()}};require(entries.isNotEmpty());for((name,bytes) in entries){val g=if(name.contains("EURO"))Game.EURO else Game.LOTTO;val input=bytes.inputStream();when{ name.startsWith("draws-")->Archive(g).also{it.merge(it.parse(bytes.toString(Charsets.UTF_8)))};name.startsWith("lab-")->Lab.restore(g,input);name.startsWith("agents-")->require(Engine.restore(input).game==g);name.startsWith("sim-extra-")->java.io.DataInputStream(input).use{d->val version=d.readInt();require(version in 1..3);val size=d.readInt();require(size in 0..2);repeat(size){d.readInt()};ExtraPool(g).also{it.load(d);if(version>=2)it.loadIds(d,version>=3)}}}};for((name,bytes) in entries){val f=AtomicFile(java.io.File(filesDir,name));val out=f.startWrite();try{out.write(bytes);f.finishWrite(out)}catch(e:Exception){f.failWrite(out);throw e}};engine=load(engine.game);loadExtra(engine.game);loadArchive();loadLabs();selected=0;remaining=0;render();showTab()};Toast.makeText(this,"Operație finalizată",Toast.LENGTH_SHORT).show()}catch(e:Exception){Toast.makeText(this,"Backup: ${e.message}",Toast.LENGTH_LONG).show()}}
    private fun restoreJson(resultCode:Int,data:android.content.Intent?){
        try{if(resultCode!=RESULT_OK)return;require(!training&&!syncing);val uri=data?.data?:error("Fișier indisponibil");val raw=contentResolver.openInputStream(uri)?.use{input->val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192);while(true){val n=input.read(buf);if(n<0)break;require(out.size().toLong()+n<=64L*1024*1024){"JSON prea mare"};out.write(buf,0,n)};out.toString("UTF-8")}?:error("Fișier indisponibil")
            val g=engine.game;val entries=JsonExport.restore(g,raw);val previous=PortableState.names(g).associateWith{name->val f=AtomicFile(java.io.File(filesDir,name));try{f.openRead().use{it.readBytes()}}catch(_:java.io.FileNotFoundException){null}}
            val backup=AtomicFile(java.io.File(filesDir,"before-json-${g.name}-${System.currentTimeMillis()}.zip"));SyncStore.write(backup){out->val z=java.util.zip.ZipOutputStream(out);for((name,bytes) in previous){if(bytes!=null){z.putNextEntry(java.util.zip.ZipEntry(name));z.write(bytes);z.closeEntry()}};z.finish();z.flush()}
            try{for((name,bytes) in entries)SyncStore.write(AtomicFile(java.io.File(filesDir,name))){it.write(bytes)}}catch(e:Exception){for((name,bytes) in previous){val f=AtomicFile(java.io.File(filesDir,name));if(bytes==null)f.delete()else SyncStore.write(f){it.write(bytes)}};throw e}
            prefs.edit().remove("adaptiveHash-$g").remove("sandboxHash-$g").remove("sandbox-$g").remove("rollbackFile-$g").putInt("desired-$g",9).apply();engine=load(g);loadExtra(g);loadArchive();loadLabs();selected=0;remaining=0;render();showTab();Toast.makeText(this,"JSON restaurat; copia anterioară salvată",Toast.LENGTH_LONG).show();ExternalVault.request(this)
        }catch(e:Exception){logError(e);Toast.makeText(this,"Import JSON: ${e.message}",Toast.LENGTH_LONG).show()}finally{backupInProgress=false;SyncStore.foreground={g,rows->applyIncoming(g,rows)};SyncStore.stateChanged={g->if(engine.game==g){live=SyncStore.readLive(this,g);render();if(tab==5||tab==13)showTab()}};handler.removeCallbacks(autoSync);handler.postDelayed(autoSync,2000)}
    }
    private fun startSession(date:java.time.LocalDate,n:Int){
        require(n in 1..100){"Alege între 1 și 100 de seturi"}
        require(!training&&!syncing&&!backupInProgress&&!SyncStore.hasValidation()){"Sistem ocupat; repetă după terminarea operației"}
        val g=engine.game;val rows=archive.draws;require(rows.isNotEmpty()){"Actualizează baza"}
        val expected=ExperimentTools.automaticTarget(g,java.time.ZonedDateTime.now(java.time.ZoneId.of("Europe/Berlin")),rows.last().date)
        require(date==expected){"Arhivă neactualizată sau dată neeligibilă; actualizează rezultatele"}
        val active=SyncStore.readLive(this,g)
        if(active.target!=null){live=active;render();showTab();return}
        require(synchronized(labReadErrors){labReadErrors["$g-history"]==null&&labReadErrors["$g-live"]==null}){"Memorie necitibilă; recuperează copia salvată"}
        prefs.edit().putInt("setLimit-$g",n).apply()
        if(active.trainedUntil==null){
            val history=readLab(g,"history");require(synchronized(labReadErrors){labReadErrors["$g-history"]==null}){"Memorie istorică necitibilă"}
            lab=history
            val needsTraining=Session.remaining(history,rows)>0
            val needsValidation=rows.size>=241&&prefs.getString("sandboxHash-$g",null)!=("v30:"+Research.digest(rows))
            if(needsTraining||needsValidation){
                go(4);trainHistory(if(needsTraining)Int.MAX_VALUE else 0){
                    if(engine.game==g&&!isFinishing&&!isDestroyed){go(5);try{startSession(date,n)}catch(e:Exception){Toast.makeText(this,"Sesiune: ${e.message}",Toast.LENGTH_LONG).show()}}
                };return
            }
            active.adopt(history)
            saveLab(active,"live")
            prefs.edit().putInt("desired-$g",active.engine.agents.size).putString("adaptiveHash-$g",Research.digest(rows)).apply()
        }
        if(SyncStore.evolve(this,active)){Toast.makeText(this,"Validare autonomă în curs; revino la START după finalizare.",Toast.LENGTH_LONG).show();return}
        active.prepare(date,rows,n,filterPatterns);check(active.pendingSets.size==n)
        saveLab(active,"live");live=active;render();showTab();screenScroll.post{screenScroll.scrollTo(0,0)}
        Toast.makeText(this,"Salvat local: $n seturi · ${live.engine.agents.size} agenți principali + ${live.extra.agents.size} extra",Toast.LENGTH_LONG).show()
    }
    private fun trainHistory(limit:Int,after:(()->Unit)?=null){if(training)return;val current=lab;val rows=archive.draws;val start=rows.count{current.lastDate!=null&&it.date<=current.lastDate};val count=minOf(limit,rows.size-start);if(count<=0&&(rows.size<240||Session.remaining(current,rows)>0||prefs.getString("sandboxHash-${current.game}",null)==("v30:"+Research.digest(rows)))){Toast.makeText(this,Session.status(current,rows),Toast.LENGTH_LONG).show();return};val clone=java.io.ByteArrayOutputStream().let{current.save(it);Lab.restore(current.game,it.toByteArray().inputStream())};training=true;SyncStore.historyForegroundBusy=true;trainingStop=false;trainingProgress=0;trainingTotal=count;showTab();Thread{try{for(i in start until start+count){if(trainingStop)break;clone.step(rows[i],rows.subList(0,i));trainingProgress=i-start+1;if(trainingProgress%25==0){saveLab(clone,"history");runOnUiThread{if(engine.game==clone.game){lab=readLab(clone.game,"history");if(tab==4)showTab() else if(tab==0&&viewMode==1)render()}}}};if(!trainingStop&&clone.lastDate==rows.lastOrNull()?.date){
            val hash="v30:"+Research.digest(rows);val key="sandboxHash-${clone.game}"
            if(prefs.getString(key,null)!=hash){
                val size=clone.engine.agents.size
                val candidate=size
                val result=NetworkReports.validate(this,clone.game,rows,size,candidate,cancel={trainingStop})
                if(!trainingStop){prefs.edit().putString("sandbox-${clone.game}",result.reason+" · diagnostic, fără înlocuirea populației active").putString(key,hash).apply()}
            }
        };saveLab(clone,"history");runOnUiThread{Toast.makeText(this,"Memorie istorică salvată local · ${clone.game}",Toast.LENGTH_LONG).show();training=false;SyncStore.historyForegroundBusy=false;if(engine.game==clone.game){lab=readLab(clone.game,"history");if(tab==4||tab==6)showTab() else if(tab==0&&viewMode==1)render()};if(!trainingStop&&clone.lastDate==rows.lastOrNull()?.date)after?.invoke()}}catch(e:Exception){runOnUiThread{training=false;SyncStore.historyForegroundBusy=false;Toast.makeText(this,"Eroare istoric: ${e.message}",Toast.LENGTH_LONG).show();if(tab==4)showTab()}}}.start()}
    private fun validDay(g:Game,d:java.time.LocalDate)=if(g==Game.EURO)d.dayOfWeek.value in listOf(2,5) else d.dayOfWeek.value in listOf(3,6)
    private fun nextDate(g:Game):java.time.LocalDate{var d=java.time.LocalDate.now().plusDays(1);while(!validDay(g,d))d=d.plusDays(1);return d}
    private var training=false
    @Volatile private var trainingStop=false
    @Volatile private var trainingProgress=0
    private var trainingTotal=0
    private fun showDetail(){val a=if(selectedExtra>=0)shownExtra().agents[selectedExtra] else shownEngine().agents[selected.coerceIn(0,shownEngine().agents.lastIndex)];detail.text="Agent ${if(selectedExtra>=0)"E" else "A"}${a.id} · ${a.hits}/${a.rounds} · ${String.format(java.util.Locale.US,"%.1f",100*a.rate)}%\nStrategie: ${Integrity.describe(a)}\nMemorie: 25 ${a.window(25).let{"${it.first}/${it.second}"}} · 100 ${a.window(100).let{"${it.first}/${it.second}"}} · total ${a.hits}/${a.rounds}\nID: ${a.stableId.take(8)} · Traseu intern: ${a.last?.path?.map{if(selectedExtra>=0)shownExtra().display(it) else it}?.joinToString(" → ") ?: "–"}";map.invalidate()}
}
