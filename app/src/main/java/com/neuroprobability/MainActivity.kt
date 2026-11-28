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
    private var tab=0
    private lateinit var tabs:Spinner
    private var historical=false
    private var lab=Lab(Game.EURO)
    private var live=Lab(Game.EURO)
    private fun labFile(g:Game,kind:String)=AtomicFile(java.io.File(filesDir,"lab-$kind-${g.name}.bin"))
    private fun readLab(g:Game,kind:String)=try{labFile(g,kind).openRead().use{Lab.restore(g,it)}}catch(e:Exception){Lab(g)}
    private fun saveLab(l:Lab,kind:String){val f=labFile(l.game,kind);val o=f.startWrite();try{l.save(o);f.finishWrite(o)}catch(e:Exception){f.failWrite(o);throw e}}
    private fun resolveLive(){val target=live.target ?: return;val row=archive.draws.firstOrNull{it.date==target} ?: return;if(live.resolve(row))saveLab(live,"live")}
    private fun loadLabs(){lab=readLab(engine.game,"history");live=readLab(engine.game,"live");resolveLive()}
    private var cursor=0
    private var syncing=false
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
    private fun load(g:Game)=try{storage(g).openRead().use{Engine.restore(it)}.also{require(it.game==g)}}catch(e:Exception){Engine(g)}
    private fun save(){val f=storage(engine.game);var stream:java.io.FileOutputStream?=null;try{stream=f.startWrite();engine.save(stream);f.finishWrite(stream)}catch(e:Exception){stream?.let{f.failWrite(it)};Toast.makeText(this,"Eroare salvare",Toast.LENGTH_SHORT).show()}}
    private val tick=object:Runnable{override fun run(){if(!running)return;repeat(minOf(remaining,if(historical)1 else 10)){if(historical){val rows=archive.draws;if(cursor>=rows.size){remaining=0;return@repeat};engine.propose(Profile(engine.game,rows.take(cursor)));engine.evaluate(rows[cursor].numbers);cursor++;prefs.edit().putString("last-history-${engine.game}",rows[cursor-1].date.toString()).apply()}else engine.simulate();remaining--};render();if(remaining>0)handler.postDelayed(this,30)else{running=false;save();render()}}}
    private fun pause(){running=false;handler.removeCallbacks(tick);save();render()}
    private fun start(n:Int){historical=false;handler.removeCallbacks(tick);remaining=n;running=true;handler.post(tick)}
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
        engine=load(Game.EURO);loadArchive();loadLabs()
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,24,24,32);setBackgroundColor(Color.rgb(12,18,26))}
        val scroll=ScrollView(this).apply{addView(root)};setContentView(scroll);scroll.setOnApplyWindowInsetsListener{v,i->if(android.os.Build.VERSION.SDK_INT>=30){val b=i.getInsets(android.view.WindowInsets.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom)};i}
        fun label(s:String)=TextView(this).apply{text=s;textSize=16f;setTextColor(Color.WHITE)}
        fun button(s:String,action:()->Unit){main.addView(Button(this).apply{text=s;setOnClickListener{action()}})}
        root.addView(label("NEUROPROBABILITY / 0.5.1"))
        val mode=Spinner(this);mode.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("Eurojackpot 5/50","Lotto 6/49"));root.addView(mode)
        tabs=Spinner(this);tabs.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("System / Agents","Statistics","Database","Updates","Learning","Live / Extra"));root.addView(tabs)
        panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};root.addView(panel);main=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};root.addView(main)
        stats=label("");main.addView(stats)
        grid=GridLayout(this).apply{columnCount=3};main.addView(grid)
        detail=label("");main.addView(detail)
        map=object:View(this@MainActivity){val paint=Paint(3);override fun onDraw(c:Canvas){super.onDraw(c);val a=engine.agents[selected];val dx=width/10f;val dy=height/5f
            fun x(n:Int)=((n-1)%10+0.5f)*dx
            fun y(n:Int)=((n-1)/10+0.5f)*dy
            paint.color=Color.rgb(220,140,60);paint.strokeWidth=3f;a.last?.path?.zipWithNext()?.forEach{(u,v)->c.drawLine(x(u),y(u),x(v),y(v),paint)}
            for(n in 1..a.size){paint.color=if(a.weights[n-1]>1.02)Color.rgb(65,220,150)else Color.LTGRAY;c.drawCircle(x(n),y(n),minOf(dx,dy)*0.26f,paint);paint.color=Color.BLACK;paint.textSize=minOf(dx,dy)*0.30f;paint.textAlign=Paint.Align.CENTER;c.drawText(n.toString(),x(n),y(n)+paint.textSize/3,paint)}}}
        main.addView(map,LinearLayout.LayoutParams(-1,260))
        for(n in listOf(1,100,1000))button("Simulează $n runde"){start(n)}
        button("Pauză"){pause()};button("Continuă"){if(remaining>0){running=true;handler.removeCallbacks(tick);handler.post(tick)}};button("Stop"){remaining=0;pause()}
        button("Extinde la 27 agenți"){pause();engine.expand();save();render()}
        button("Resetare"){android.app.AlertDialog.Builder(this).setMessage("Ștergi memoria acestui mod?").setNegativeButton("Nu",null).setPositiveButton("Da"){_,_->remaining=0;pause();engine=Engine(engine.game);cursor=0;prefs.edit().remove("last-history-${engine.game}").apply();selected=0;save();render()}.show()}
        mode.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:View?,pos:Int,id:Long){val g=if(pos==0)Game.EURO else Game.LOTTO;if(engine.game!=g){remaining=0;pause();engine=load(g);loadArchive();loadLabs();historical=false;selected=0;render();showTab();sync()}}}
        tabs.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:View?,pos:Int,id:Long){tab=pos;showTab()}}
        render();showTab();sync()
    }
    override fun onStart(){super.onStart();handler.removeCallbacks(autoSync);handler.post(autoSync)}
    override fun onStop(){super.onStop();handler.removeCallbacks(autoSync);pause()}
    private fun render(){stats.text="Runde: ${engine.round} · Agenți: ${engine.agents.size}\nUltima simulare: ${engine.lastDraw.sorted().joinToString()}\nBază: ${archive.draws.lastOrNull()?.let{ "${it.date}: ${it.numbers.sorted().joinToString()}" } ?: "—"}\nRămase: $remaining";grid.removeAllViews();val average=engine.agents.map{it.rate}.average();for((i,a) in engine.agents.withIndex())grid.addView(TextView(this).apply{text="◎ A${a.id}\n${a.last?.number ?: "–"}\n${a.hits}/${a.rounds}";gravity=Gravity.CENTER;setPadding(20,12,20,12);textSize=16f;setTextColor(if(a.rounds>=20&&a.rate>average)Color.rgb(65,220,150)else Color.WHITE);setOnClickListener{selected=i;showDetail()}});showDetail()}
    private fun loadArchive(){archive=Archive(engine.game);val file=archiveFile(engine.game);try{file.openRead().bufferedReader().use{archive.merge(archive.parse(it.readText()))}}catch(e:java.io.FileNotFoundException){}catch(e:Exception){Toast.makeText(this,"Eroare baza locală: ${e.message}",Toast.LENGTH_LONG).show()};reindex()}
    private fun reindex(){val date=prefs.getString("last-history-${engine.game}",null);cursor=if(date==null)0 else archive.draws.count{it.date.toString()<=date}}
    private fun archiveFile(g:Game)=AtomicFile(java.io.File(filesDir,"draws-${g.name}.csv"))
    private fun persist(a:Archive){val f=archiveFile(a.game);val out=f.startWrite();try{out.write(a.csv().toByteArray());f.finishWrite(out)}catch(e:Exception){f.failWrite(out);throw e}}
    private fun readArchive(g:Game):Archive{val a=Archive(g);try{archiveFile(g).openRead().bufferedReader().use{a.merge(a.parse(it.readText()))}}catch(e:java.io.FileNotFoundException){};return a}
    private fun sync(){if(syncing)return;syncing=true;showTab();Thread{for(g in Game.values()){try{val conn=java.net.URL(Archive(g).url).openConnection() as java.net.HttpURLConnection;conn.connectTimeout=10000;conn.readTimeout=15000;val csv=try{conn.inputStream.bufferedReader().use{it.readText()}}finally{conn.disconnect()};val incoming=Archive(g).parse(csv,true);runOnUiThread{try{val copy=if(engine.game==g)Archive(g).also{it.merge(archive.draws)} else readArchive(g);val added=copy.merge(incoming);persist(copy);if(engine.game==g){archive=copy;reindex();resolveLive();render()}else{val other=readLab(g,"live");val row=copy.draws.firstOrNull{it.date==other.target};if(row!=null && other.resolve(row))saveLab(other,"live")};prefs.edit().putString("success-$g",java.time.Instant.now().toString()).putString("status-$g","$added extrageri noi").apply()}catch(e:Exception){prefs.edit().putString("status-$g","Eroare: ${e.message}").apply()}}}catch(e:Exception){runOnUiThread{prefs.edit().putString("status-$g","Offline / ${e.message}").apply()}}};runOnUiThread{syncing=false;showTab()}}.start()}
    private fun localTime(raw:String?):String=try{java.time.Instant.parse(raw).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss"))}catch(e:Exception){"—"}
    private fun showTab(){if(!::panel.isInitialized)return;panel.removeAllViews();main.visibility=if(tab==0)View.VISIBLE else View.GONE
        fun text(s:String){panel.addView(TextView(this).apply{text=s;textSize=16f;setTextColor(Color.WHITE)})}
        fun b(s:String,action:()->Unit){panel.addView(Button(this).apply{text=s;setOnClickListener{action()}})}
        when(tab){1->{val p=Profile(engine.game,archive.draws);text("Statistici · ${archive.draws.size} extrageri · cald/rece = frecvență 50 runde față de media teoretică");for(n in 1..engine.game.size){val k=minOf(50,archive.draws.size);val expected=k*engine.game.drawn.toDouble()/engine.game.size;val c=p.count(n,50);text("$n · ${if(k==0)"—" else if(c>expected)"CALD" else if(c<expected)"RECE" else "NEUTRU"} · 10:${p.count(n,10)} 25:${p.count(n,25)} 50:$c 100:${p.count(n,100)} 500:${p.count(n,500)} · total:${p.count(n,archive.draws.size)} · absență:${p.gap(n)}")}}
        2->{text("${archive.draws.size} extrageri · ${archive.draws.firstOrNull()?.date ?: "—"} – ${archive.draws.lastOrNull()?.date ?: "—"}");val date=EditText(this).apply{hint="AAAA-LL-ZZ";setText(java.time.LocalDate.now().toString())};val nums=EditText(this).apply{hint="Numere separate prin spațiu"};val extra=EditText(this).apply{hint=if(engine.game==Game.EURO)"2 numere Euro" else "Superzahl 0–9"};panel.addView(date);panel.addView(nums);panel.addView(extra);b("Adaugă manual"){try{pause();val copy=Archive(engine.game);copy.merge(archive.draws);val values=nums.text.toString().trim().split(Regex("[ ,;]+" )).map{it.toInt()};require(values.size==engine.game.drawn);val added=copy.merge(listOf(Draw(java.time.LocalDate.parse(date.text.toString()),values.toSet(),extra.text.toString().trim().takeIf{it.isNotEmpty()}?.split(Regex("[ ,;]+"))?.map{it.toInt()}?.toSet()?:emptySet())));persist(copy);archive=copy;reindex();resolveLive();render();Toast.makeText(this,if(added==0)"Deja existent" else "Salvat",Toast.LENGTH_SHORT).show();showTab()}catch(e:Exception){Toast.makeText(this,"Date invalide / ${e.message}",Toast.LENGTH_LONG).show()}};archive.draws.takeLast(50).asReversed().forEach{text("${it.date}: ${it.numbers.sorted().joinToString()} | Extra: ${it.extra.sorted().joinToString()}")}}
        3->{text("Sursă: ${archive.url}\nUltima sincronizare reușită: ${localTime(prefs.getString("success-${engine.game}",null))}\nUltima extragere: ${archive.draws.lastOrNull()?.date ?: "—"}\nStare: ${if(syncing)"Se descarcă" else prefs.getString("status-${engine.game}","—")}");b("Actualizează acum"){sync()}}
        4->{text("Istoric separat · ${lab.engine.round} runde · ultima dată ${lab.lastDate?:"—"}");b("Antrenează următoarele 100"){trainHistory(100)};b("Antrenează tot istoricul rămas"){trainHistory(Int.MAX_VALUE)};b("Extinde agenții istorici"){if(!training)lab.engine.expand();saveLab(lab,"history");showTab()};lab.engine.agents.forEach{text("A${it.id}: ${it.hits}/${it.rounds}")};text("Extra separat");lab.extra.agents.forEach{text("E${it.id}: ${it.hits}/${it.rounds}")};lab.history.takeLast(10).asReversed().forEach{text(it)}}
        5->{text("Live · țintă: ${live.target?:"—"} · evaluate: ${live.engine.round} · ultima: ${live.lastDate?:"—"}");val date=EditText(this).apply{hint="Data viitoare AAAA-LL-ZZ";setText(nextDate(engine.game).toString())};panel.addView(date);b("Salvează selecțiile înainte de extragere"){try{val d=java.time.LocalDate.parse(date.text.toString());require(d>java.time.LocalDate.now() && validDay(engine.game,d));live.prepare(d,archive.draws);saveLab(live,"live");showTab()}catch(e:Exception){Toast.makeText(this,"Data invalidă sau sesiune deja deschisă",Toast.LENGTH_LONG).show()}};live.engine.agents.forEach{text("A${it.id}: ${it.last?.number?:"—"} · ${it.hits}/${it.rounds}")};text("Agenți extra independenți");live.extra.agents.forEach{text("E${it.id}: ${it.last?.number?.let{n->live.extra.display(n)}?:"—"} · ${it.hits}/${it.rounds}")};live.history.takeLast(10).asReversed().forEach{text(it)}}}

    }
    private fun trainHistory(limit:Int){if(training)return;training=true;val l=lab;val rows=archive.draws;var i=rows.count{l.lastDate!=null && it.date<=l.lastDate};var left=limit;val task=object:Runnable{override fun run(){try{repeat(5){if(i<rows.size && left>0){l.step(rows[i],rows.take(i));i++;left--;if(i%100==0)saveLab(l,"history")}};if(i<rows.size&&left>0){handler.postDelayed(this,1)}else{saveLab(l,"history");training=false;if(lab===l)showTab()}}catch(e:Exception){training=false;Toast.makeText(this@MainActivity,"Eroare istoric: ${e.message}",Toast.LENGTH_LONG).show()}}};handler.post(task)}
    private fun validDay(g:Game,d:java.time.LocalDate)=if(g==Game.EURO)d.dayOfWeek.value in listOf(2,5) else d.dayOfWeek.value in listOf(3,6)
    private fun nextDate(g:Game):java.time.LocalDate{var d=java.time.LocalDate.now().plusDays(1);while(!validDay(g,d))d=d.plusDays(1);return d}
    private var training=false
    private fun showDetail(){val a=engine.agents[selected];detail.text="Agent ${a.id} · traseu intern\n${a.last?.path?.joinToString(" → ") ?: "–"}";map.invalidate()}
}
