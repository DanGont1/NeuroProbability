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
    private val tick=object:Runnable{override fun run(){if(!running)return;repeat(minOf(remaining,10)){engine.simulate();remaining--};render();if(remaining>0)handler.postDelayed(this,30)else{running=false;save();render()}}}
    private fun pause(){running=false;handler.removeCallbacks(tick);save();render()}
    private fun start(n:Int){handler.removeCallbacks(tick);remaining=n;running=true;handler.post(tick)}
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
        engine=load(Game.EURO)
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,60,24,32);setBackgroundColor(Color.rgb(12,18,26))}
        setContentView(ScrollView(this).apply{addView(root)})
        fun label(s:String)=TextView(this).apply{text=s;textSize=16f;setTextColor(Color.WHITE)}
        fun button(s:String,action:()->Unit){root.addView(Button(this).apply{text=s;setOnClickListener{action()}})}
        root.addView(label("NEUROPROBABILITY / 0.2"))
        val mode=Spinner(this);mode.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("Eurojackpot 5/50","Lotto 6/49"));root.addView(mode)
        stats=label("");root.addView(stats)
        grid=GridLayout(this).apply{columnCount=3};root.addView(grid)
        detail=label("");root.addView(detail)
        map=object:View(this@MainActivity){val paint=Paint(3);override fun onDraw(c:Canvas){super.onDraw(c);val a=engine.agents[selected];val dx=width/10f;val dy=height/5f
            fun x(n:Int)=((n-1)%10+0.5f)*dx
            fun y(n:Int)=((n-1)/10+0.5f)*dy
            paint.color=Color.rgb(220,140,60);paint.strokeWidth=3f;a.last?.path?.zipWithNext()?.forEach{(u,v)->c.drawLine(x(u),y(u),x(v),y(v),paint)}
            for(n in 1..a.size){paint.color=if(a.weights[n-1]>1.02)Color.rgb(65,220,150)else Color.LTGRAY;c.drawCircle(x(n),y(n),minOf(dx,dy)*0.26f,paint);paint.color=Color.BLACK;paint.textSize=minOf(dx,dy)*0.30f;paint.textAlign=Paint.Align.CENTER;c.drawText(n.toString(),x(n),y(n)+paint.textSize/3,paint)}}}
        root.addView(map,LinearLayout.LayoutParams(-1,260))
        for(n in listOf(1,100,1000))button("Simulează $n runde"){start(n)}
        button("Pauză"){pause()};button("Continuă"){if(remaining>0){running=true;handler.removeCallbacks(tick);handler.post(tick)}};button("Stop"){remaining=0;pause()}
        button("Extinde la 27 agenți"){pause();engine.expand();save();render()}
        button("Resetare"){android.app.AlertDialog.Builder(this).setMessage("Ștergi memoria acestui mod?").setNegativeButton("Nu",null).setPositiveButton("Da"){_,_->remaining=0;pause();engine=Engine(engine.game);selected=0;save();render()}.show()}
        mode.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:View?,pos:Int,id:Long){val g=if(pos==0)Game.EURO else Game.LOTTO;if(engine.game!=g){remaining=0;pause();engine=load(g);selected=0;render()}}}
        render()
    }
    override fun onStop(){super.onStop();pause()}
    private fun render(){stats.text="Runde: ${engine.round} · Agenți: ${engine.agents.size}\nUltima extragere: ${engine.lastDraw.sorted().joinToString()}\nRămase: $remaining";grid.removeAllViews();val average=engine.agents.map{it.rate}.average();for((i,a) in engine.agents.withIndex())grid.addView(TextView(this).apply{text="◎ A${a.id}\n${a.last?.number ?: "–"}\n${a.hits}/${a.rounds}";gravity=Gravity.CENTER;setPadding(20,12,20,12);textSize=16f;setTextColor(if(a.rounds>=20&&a.rate>average)Color.rgb(65,220,150)else Color.WHITE);setOnClickListener{selected=i;showDetail()}});showDetail()}
    private fun showDetail(){val a=engine.agents[selected];detail.text="Agent ${a.id} · traseu intern\n${a.last?.path?.joinToString(" → ") ?: "–"}";map.invalidate()}
}
