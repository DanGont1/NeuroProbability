package com.neuroprobability

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.*

class MainActivity:Activity(){
    private var engine=Engine(Game.EURO)
    private lateinit var root:LinearLayout
    private lateinit var stats:TextView
    private lateinit var grid:GridLayout
    private lateinit var detail:TextView
    private var selected=0
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
        root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,60,24,32);setBackgroundColor(Color.rgb(12,18,26))}
        val scroll=ScrollView(this);scroll.addView(root);setContentView(scroll)
        root.addView(TextView(this).apply{text="NEUROPROBABILITY / 0.1";textSize=23f;setTextColor(Color.WHITE)})
        val mode=Spinner(this);mode.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("Eurojackpot 5/50","Lotto 6/49"));root.addView(mode)
        mode.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:android.view.View?,pos:Int,id:Long){val g=if(pos==0)Game.EURO else Game.LOTTO;if(engine.game!=g){engine=Engine(g);render()}}}
        stats=TextView(this).apply{setTextColor(Color.WHITE);textSize=16f};root.addView(stats)
        grid=GridLayout(this).apply{columnCount=3};root.addView(grid)
        detail=TextView(this).apply{setTextColor(Color.LTGRAY);textSize=15f};root.addView(detail)
        for(n in listOf(1,100,1000))root.addView(Button(this).apply{text="Simulează $n runde";setOnClickListener{repeat(n){engine.simulate()};render()}})
        render()
    }
    private fun render(){stats.text="Runde simulate: ${engine.round}\nUltima extragere: ${engine.lastDraw.sorted().joinToString()}";grid.removeAllViews()
        val average=engine.agents.map{it.rate}.average()
        for((i,a) in engine.agents.withIndex())grid.addView(TextView(this).apply{val strong=engine.round>0 && a.rate>average;text="◎ A${a.id}\n${a.last?.number ?: "–"}\n${a.hits}/${a.rounds}";gravity=Gravity.CENTER;setPadding(24,24,24,24);textSize=17f;setTextColor(if(strong)Color.rgb(65,220,150)else Color.WHITE);setOnClickListener{selected=i;showDetail()}})
        showDetail()
    }
    private fun showDetail(){val a=engine.agents[selected];detail.text="Agent ${a.id} · traseu intern\n${a.last?.path?.joinToString(" → ") ?: "–"}\nHartă ponderi\n"+a.weights.mapIndexed{i,w->"${i+1}: ${String.format(java.util.Locale.US,"%.2f",w)}"}.chunked(5).joinToString("\n"){it.joinToString("   ")}}
}
