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
        engine=load(Game.EURO);loadArchive()
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,24,24,32);setBackgroundColor(Color.rgb(12,18,26))}
        val scroll=ScrollView(this).apply{addView(root)};setContentView(scroll);scroll.setOnApplyWindowInsetsListener{v,i->if(android.os.Build.VERSION.SDK_INT>=30){val b=i.getInsets(android.view.WindowInsets.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom)};i}
        fun label(s:String)=TextView(this).apply{text=s;textSize=16f;setTextColor(Color.WHITE)}
        fun button(s:String,action:()->Unit){main.addView(Button(this).apply{text=s;setOnClickListener{action()}})}
        root.addView(label("NEUROPROBABILITY / 0.5"))
        val mode=Spinner(this);mode.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("Eurojackpot 5/50","Lotto 6/49"));root.addView(mode)
        tabs=Spinner(this);tabs.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("System / Agents","Statistics","Database","Updates","Learning"));root.addView(tabs)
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
        mode.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:View?,pos:Int,id:Long){val g=if(pos==0)Game.EURO else Game.LOTTO;if(engine.game!=g){remaining=0;pause();engine=load(g);loadArchive();historical=false;selected=0;render();showTab();sync()}}}
        tabs.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:View?,pos:Int,id:Long){tab=pos;showTab()}}
        render();showTab();sync()
    }
    override fun onStart(){super.onStart();handler.removeCallbacks(autoSync);handler.post(autoSync)}
    override fun onStop(){super.onStop();handler.removeCallbacks(autoSync);pause()}
    private fun render(){stats.text="Runde: ${engine.round} · Agenți: ${engine.agents.size}\nUltima extragere: ${engine.lastDraw.sorted().joinToString()}\nRămase: $remaining";grid.removeAllViews();val average=engine.agents.map{it.rate}.average();for((i,a) in engine.agents.withIndex())grid.addView(TextView(this).apply{text="◎ A${a.id}\n${a.last?.number ?: "–"}\n${a.hits}/${a.rounds}";gravity=Gravity.CENTER;setPadding(20,12,20,12);textSize=16f;setTextColor(if(a.rounds>=20&&a.rate>average)Color.rgb(65,220,150)else Color.WHITE);setOnClickListener{selected=i;showDetail()}});showDetail()}
    private fun loadArchive(){archive=Archive(engine.game);val file=archiveFile(engine.game);try{file.openRead().bufferedReader().use{archive.merge(archive.parse(it.readText()))}}catch(e:java.io.FileNotFoundException){}catch(e:Exception){Toast.makeText(this,"Eroare baza locală: ${e.message}",Toast.LENGTH_LONG).show()};reindex()}
    private fun reindex(){val date=prefs.getString("last-history-${engine.game}",null);cursor=if(date==null)0 else archive.draws.count{it.date.toString()<=date}}
    private fun archiveFile(g:Game)=AtomicFile(java.io.File(filesDir,"draws-${g.name}.csv"))
    private fun persist(a:Archive){val f=archiveFile(a.game);val out=f.startWrite();try{out.write(a.csv().toByteArray());f.finishWrite(out)}catch(e:Exception){f.failWrite(out);throw e}}
    private fun sync(){if(syncing)return;syncing=true;val g=engine.game;val url=archive.url;showTab();Thread{try{val conn=java.net.URL(url).openConnection() as java.net.HttpURLConnection;conn.connectTimeout=10000;conn.readTimeout=15000;val csv=try{conn.inputStream.bufferedReader().use{it.readText()}}finally{conn.disconnect()};val incoming=Archive(g).parse(csv,true);runOnUiThread{try{if(engine.game==g){pause();val copy=Archive(g);copy.merge(archive.draws);val added=copy.merge(incoming);persist(copy);archive=copy;reindex();prefs.edit().putString("success-$g",java.time.Instant.now().toString()).putString("status-$g","$added extrageri noi").apply()}}catch(e:Exception){prefs.edit().putString("status-$g","Eroare: ${e.message}").apply()}finally{syncing=false;showTab()}}}catch(e:Exception){runOnUiThread{syncing=false;prefs.edit().putString("status-$g","Offline / ${e.message}").apply();showTab()}}}.start()}
    private fun showTab(){if(!::panel.isInitialized)return;panel.removeAllViews();main.visibility=if(tab==0)View.VISIBLE else View.GONE
        fun text(s:String){panel.addView(TextView(this).apply{text=s;textSize=16f;setTextColor(Color.WHITE)})}
        fun b(s:String,action:()->Unit){panel.addView(Button(this).apply{text=s;setOnClickListener{action()}})}
        when(tab){1->{val p=Profile(engine.game,archive.draws);text("Statistici · ${archive.draws.size} extrageri · cald/rece = frecvență 50 runde față de media teoretică");for(n in 1..engine.game.size){val k=minOf(50,archive.draws.size);val expected=k*engine.game.drawn.toDouble()/engine.game.size;val c=p.count(n,50);text("$n · ${if(k==0)"—" else if(c>expected)"CALD" else if(c<expected)"RECE" else "NEUTRU"} · 10:${p.count(n,10)} 25:${p.count(n,25)} 50:$c 100:${p.count(n,100)} 500:${p.count(n,500)} · total:${p.count(n,archive.draws.size)} · absență:${p.gap(n)}")}}
        2->{text("${archive.draws.size} extrageri · ${archive.draws.firstOrNull()?.date ?: "—"} – ${archive.draws.lastOrNull()?.date ?: "—"}");val date=EditText(this).apply{hint="AAAA-LL-ZZ";setText(java.time.LocalDate.now().toString())};val nums=EditText(this).apply{hint="Numere separate prin spațiu"};panel.addView(date);panel.addView(nums);b("Adaugă manual"){try{pause();val copy=Archive(engine.game);copy.merge(archive.draws);val values=nums.text.toString().trim().split(Regex("[ ,;]+" )).map{it.toInt()};require(values.size==engine.game.drawn);val added=copy.merge(listOf(Draw(java.time.LocalDate.parse(date.text.toString()),values.toSet())));persist(copy);archive=copy;reindex();Toast.makeText(this,if(added==0)"Deja existent" else "Salvat",Toast.LENGTH_SHORT).show();showTab()}catch(e:Exception){Toast.makeText(this,"Date invalide / ${e.message}",Toast.LENGTH_LONG).show()}};archive.draws.takeLast(50).asReversed().forEach{text("${it.date}: ${it.numbers.sorted().joinToString()}")}}
        3->{text("Sursă: ${archive.url}\nUltima sincronizare reușită: ${prefs.getString("success-${engine.game}","—")}\nUltima extragere: ${archive.draws.lastOrNull()?.date ?: "—"}\nStare: ${if(syncing)"Se descarcă" else prefs.getString("status-${engine.game}","—")}");b("Actualizează acum"){sync()}}
        4->{text("Antrenament istoric cronologic. Poziție: $cursor / ${archive.draws.size}. Pornește o sesiune nouă pentru a separa memoria simulată de cea istorică.");b("Sesiune istorică nouă (reset agenți)"){android.app.AlertDialog.Builder(this).setMessage("Resetezi agenții acestui joc?").setNegativeButton("Nu",null).setPositiveButton("Da"){_,_->pause();engine=Engine(engine.game);cursor=0;prefs.edit().remove("last-history-${engine.game}").apply();selected=0;save();showTab()}.show()};b("Antrenează 100 runde istorice"){if(archive.draws.isNotEmpty()){pause();historical=true;remaining=100;running=true;handler.post(tick);tabs.setSelection(0);tab=0;showTab()}};b("Antrenează tot istoricul rămas"){if(archive.draws.size>cursor){pause();historical=true;remaining=archive.draws.size-cursor;running=true;handler.post(tick);tabs.setSelection(0);tab=0;showTab()}}}}
    }
    private fun showDetail(){val a=engine.agents[selected];detail.text="Agent ${a.id} · traseu intern\n${a.last?.path?.joinToString(" → ") ?: "–"}";map.invalidate()}
}
