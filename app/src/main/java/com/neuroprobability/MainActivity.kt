package com.neuroprobability

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.Executors
import org.json.JSONObject
import kotlin.math.abs

class MainActivity:Activity(){
    private lateinit var store:ResearchStore
    private val balance by lazy { BalanceReader(store,BalanceQuotes(this)) }
    private lateinit var root:LinearLayout
    private val worker=Executors.newSingleThreadExecutor()
    private val uiAudio by lazy { UiAudio(this) }
    private val cloud by lazy { CloudBackup(this) }
    private var busy=false
    private var page="home"
    private var section="home"
    private var pendingExport:ByteArray?=null
    private var detailId:String?=null
    private var archiveModel:String?=null
    private var archiveCurrent=false
    private val bg=Color.rgb(17,24,32);private val panel=Color.rgb(31,43,53);private val fg=Color.rgb(232,239,244);private val muted=Color.rgb(165,183,196)
    private val hot=Color.rgb(248,167,92);private val warm=Color.rgb(241,218,122);private val cold=Color.rgb(125,194,249);private val positive=Color.rgb(122,217,162)
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);volumeControlStream=android.media.AudioManager.STREAM_MUSIC;store=ResearchStore(this);window.statusBarColor=bg;window.navigationBarColor=bg;try{store.archive();home();SyncJob.schedule(this,false)}catch(e:Exception){screen("Eroare de inițializare","home");label(e.message?:"Eroare")}}
    override fun onResume(){super.onResume();if(!::store.isInitialized||busy)return;if(page=="home")home() else if(page=="lottoHome")lottoHome() else if(page=="euroHome")euroHome() else if(page=="kenoHome")kenoHome() else if(page=="active")activeForecasts() else if(page=="results")results() else if(page=="detail")store.forecasts().firstOrNull{it.getString("id")==detailId}?.let{detail(it)}}
    override fun onDestroy(){worker.shutdownNow();uiAudio.close();super.onDestroy()}
    private fun screen(title:String,p:String){page=p;section=when{p=="home"||p=="backup"||p=="cloud"->"home";p=="busy"->section;p.startsWith("euro")->"euro";p.startsWith("keno")->"keno";else->"lotto"};val sc=ScrollView(this).apply{setBackgroundColor(bg);isFillViewport=true};root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(16),dp(18),dp(28))};sc.addView(root);setContentView(sc);sc.setOnApplyWindowInsetsListener{v,i->v.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom);i};sc.requestApplyInsets();label(title,25,UiPalette.accent(section),true);when(p){"home","busy"->Unit;"lottoHome","euroHome","kenoHome","backup","cloud"->button("‹ Meniu jocuri"){home()};else->button(when(section){"euro"->"‹ Meniu EuroJackpot";"keno"->"‹ Meniu KENO";else->"‹ Meniu LOTTO 6aus49"}){returnToSection()}}}
    private fun returnToSection(){when(section){"euro"->euroHome();"keno"->kenoHome();"lotto"->lottoHome();else->home()}}
    private fun dp(i:Int)=(i*resources.displayMetrics.density+.5f).toInt()
    private fun label(s:String,size:Int=15,color:Int=fg,bold:Boolean=false):TextView=TextView(this).apply{text=s;textSize=size.toFloat();setTextColor(color);if(bold)setTypeface(null,Typeface.BOLD);setPadding(0,dp(6),0,dp(6));root.addView(this)}
    private fun button(s:String,action:()->Unit){
        val style=UiPalette.button(s,section,page)
        val b=Button(this).apply{
            text=if(style.game||style==UiPalette.navigation&&s.startsWith("‹"))s else "${style.icon}  $s"
            if(style.game){
                val iconId=when(style.key){"lotto"->R.drawable.np_premium_lotto;"euro"->R.drawable.np_premium_euro;else->R.drawable.np_premium_keno}
                val left=requireNotNull(getDrawable(iconId)).apply{setBounds(0,0,dp(46),dp(46))}
                val right=requireNotNull(getDrawable(R.drawable.np_game_arrow)).apply{setBounds(0,0,dp(18),dp(18))}
                setCompoundDrawablesRelative(left,null,right,null);compoundDrawablePadding=dp(12)
            }
            contentDescription=s
            isAllCaps=false
            setTextColor(fg)
            textSize=if(style.game)17f else 14f
            setTypeface(null,if(style.game||style==UiPalette.generation)Typeface.BOLD else Typeface.NORMAL)
            gravity=Gravity.START or Gravity.CENTER_VERTICAL
            minHeight=dp(if(style.game)68 else 52)
            backgroundTintList=null
            val shape=android.graphics.drawable.GradientDrawable().apply{
                cornerRadius=dp(12).toFloat();setColor(style.fill)
            }
            background=android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),shape,null)
            setPadding(dp(16),dp(10),dp(14),dp(10))
            isSoundEffectsEnabled=false
            setOnClickListener{if(!busy)try{if(!s.startsWith("Test sunet"))uiAudio.play(style.key);action()}catch(e:Exception){message(e.message?:"Eroare")}}
        }
        root.addView(b,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(if(style.game)12 else 8)})
    }
    private fun field(s:String,v:String):EditText{label(s,13,muted);return EditText(this).apply{setText(v);setTextColor(fg);setSingleLine(true);root.addView(this)}}
    private fun message(s:String){AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK",null).show()}
    private fun modelPicker(title:String,callback:(String)->Unit){val names=Config.presets.map{"${it.model} · ${store.getConfig(it.model).windows.joinToString("+")}"}.toTypedArray();AlertDialog.Builder(this).setTitle(title).setItems(names){_,i->callback(Config.presets[i].model)}.show()}
    private fun modelLabel(c:Config)="${c.id()} · ${c.windows.joinToString("+")} · ${c.count} combinații · max. ${c.overlap} comune"
    private fun euroHome(){
        screen("EuroJackpot · 5/50 + 2/12","euroHome")
        val rows=store.euro.archive();val total=store.euro.count()
        label("Bază activă: ${rows.size}/50 extrageri · ultima ${rows.last().date}",17,positive,true)
        label("Următoarea rundă: ${EuroCore.next(rows.last().date)} · Observer: $total runde",14,muted)
        label("TESTARE ȘI ANALIZĂ",13,muted,true)
        val model=store.euro.activeModel();label("Model activ: $model · ${EuroCore.windows[model.takeLast(1).toInt()-1].joinToString("+")}",14,positive,true)
        button("Pronostic virtual nou · model activ"){task("EuroJackpot · salvare plan",{store.euro.generatePlan()}){p->euroPlanModel(p,model)}}
        button("Test virtual · toate cele 4 modele"){task("EuroJackpot · salvare plan",{store.euro.generatePlan()}){p->euroPlan(p)}}
        button("Pronosticuri active · vezi toate"){euroActive()}
        button("Frecvențe și ranguri F/C/R · 50"){euroAnalysis(rows,false)}
        button("Eurozahlen · frecvențe și ranguri · 12"){euroAnalysis(rows,true)}
        label("REZULTATE ȘI STATISTICI",13,muted,true);button("Bilanț financiar virtual · câștig / pierdere"){balanceHome("euro")}
        button("Rezultate / rapoarte datate · 4 modele"){euroReports(0)}
        button("Performanță · bare și procente"){task("Performanță EuroJackpot",{store.euro.totals()}){euroPerformance(it)}}
        button("Statistici comparative · 4 modele"){task("Comparație EuroJackpot",{store.euro.totals()}){euroComparison(it)}}
        button("Observer · $total runde · 52 configurații"){euroObserver(0)}
        label("BAZĂ DE DATE ȘI ACTUALIZARE",13,muted,true)
        button("Bază CSV · 50 extrageri"){euroCsv(rows)}
        button("Actualizare online · o singură rundă"){euroSync()}
        button("Import CSV · extrageri lipsă"){pick(104)}
        button("Adaugă extragere manual"){euroManual()}
        label("CONFIGURAȚII ȘI VERIFICARE",13,muted,true)
        button("Setări algoritm · model activ"){euroProtocol()}
        button("Resetare experiment EuroJackpot"){euroReset()}
        button("Test motor și SQLite · izolat"){task("Test EuroJackpot",{store.euro.selfTest(rows)}){r->screen("Test EuroJackpot","euroTest");label(r,15,positive)}}
        button("Backup / Restore comun"){backup()}
        label("Testare virtuală, fără estimări ale șanselor viitoare. Generează planul înainte de actualizare. O singură rundă per actualizare; LOTTO rămâne separat.",12,muted)
    }
    private fun euroReset(){
        AlertDialog.Builder(this).setTitle("Resetare exclusiv EuroJackpot")
            .setMessage("Șterge planurile și istoricul Observer EuroJackpot și revine la 50 de extrageri până la 27.11.2026. LOTTO nu este modificat. Exportă backup înainte, dacă vrei să păstrezi istoricul vechi.")
            .setNegativeButton("Anulează",null).setPositiveButton("Resetează EuroJackpot"){_,_->task("Resetare EuroJackpot",{store.euro.resetExperiment()}){r->euroHome();message(r)}}.show()
    }
    private fun euroActive(){
        val p=store.euro.activePlan()
        if(p!=null){euroPlan(p);return}
        val last=store.euro.page(0).firstOrNull()
        if(last!=null)euroReferenceRound(store.euro.detail(last),0)
        else message("Nu există un plan salvat. Generează întâi testul virtual.")
    }
    private fun euroSync(){
        val p=store.euro.activePlan()
        val target=EuroCore.next(store.euro.archive().last().date).toString()
        task("EuroJackpot · actualizare",{cloudAfter{store.euro.online()}}){msg->
            if(store.euro.page(0).firstOrNull()==target)euroReferenceRound(store.euro.detail(target),0)
            else if(p!=null)euroPlan(p) else euroHome()
            message(msg)
        }
    }
    private fun euroLegend(){
        label("F = fierbinte",12,hot,true);label("C = cald",12,warm,true);label("R = rece",12,cold,true)
        label("5 numere principale + 2 Eurozahlen. După verificare, verde = potrivire exactă; zona F/C/R rămâne cea de la generare.",12,muted)
    }
    private fun euroPlan(p:JSONObject){
        screen("EuroJackpot · pronosticuri virtuale","euroPlan")
        label("Runda ${p.getString("date")} · 4 modele · 40 selecții",17,positive,true)
        label(store.euro.planLabel(p.getString("date")),13,muted)
        label("Salvat: ${p.getString("created")} · Observer: 52 configurații fixate înainte de import.",12,muted)
        button("Actualizează și verifică rezultatul"){euroSync()}
        euroLegend()
        for(m in objects(p.getJSONObject("data").getJSONArray("models")))euroPlanRows(m)
        label("Selecții experimentale salvate. Nu se recalculează după import.",12,muted)
    }
    private fun euroPlanModel(p:JSONObject,model:String){
        screen("EuroJackpot · $model","euroPlanModel")
        label("Runda ${p.getString("date")} · plan fixat",16,positive,true)
        label(store.euro.planLabel(p.getString("date")),13,muted)
        button("Toate cele 4 modele · 40 selecții"){euroPlan(p)}
        button("Actualizează și verifică rezultatul"){euroSync()}
        euroLegend()
        euroPlanRows(objects(p.getJSONObject("data").getJSONArray("models")).single{it.getString("id")==model})
    }
    private fun euroPlanRows(m:JSONObject){
        val t=objects(m.getJSONArray("trials")).single{it.getString("id")=="REF"}
        label("${m.getString("id")} · ${ints(m.getJSONArray("windows")).joinToString("+")} · 10 selecții",17,positive,true)
        euroSelectionRows(m,ObserverLedger.texts(t.getJSONArray("chosen")),null)
    }
    private fun euroSelectionRows(m:JSONObject,rows:List<String>,actual:EuroDraw?){
        val mainZones=objects(m.getJSONArray("main")).associate{it.getInt("n") to it.getInt("zone")}
        val extraZones=objects(m.getJSONArray("extra")).associate{it.getInt("n") to it.getInt("zone")}
        for((i,x) in rows.withIndex()){
            val pair=x.substringBefore(" · ").split(" + ")
            val main=pair[0].split(" ").map{it.toInt()};val extra=pair[1].split(" ").map{it.toInt()}
            val hits=actual?.let{d->"${main.count{it in d.main}}+${extra.count{it in d.extra}}"}
            euroTicketRow(i+1,main,extra,mainZones,extraZones,actual,hits)
        }
    }
    private fun euroTicketRow(index:Int,main:List<Int>,extra:List<Int>,mainZones:Map<Int,Int>,extraZones:Map<Int,Int>,actual:EuroDraw?,hits:String?){
        val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setBackgroundColor(panel);setPadding(dp(2),dp(4),dp(2),dp(4))}
        fun cell(textValue:String,color:Int,weight:Float,size:Float,bold:Boolean=false){
            line.addView(TextView(this).apply{text=textValue;textSize=size;gravity=Gravity.CENTER;setTextColor(color);if(bold)setTypeface(null,Typeface.BOLD)},LinearLayout.LayoutParams(0,-2,weight))
        }
        fun number(n:Int,z:Int,matched:Boolean){
            val color=if(matched)positive else zoneColor(z)
            val tile=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER}
            tile.addView(TextView(this).apply{text="%02d".format(n);textSize=15f;gravity=Gravity.CENTER;setTextColor(color);setTypeface(null,Typeface.BOLD);background=android.graphics.drawable.GradientDrawable().apply{cornerRadius=dp(6).toFloat();setColor(if(matched)Color.rgb(33,81,62)else Color.rgb(45,58,68));setStroke(dp(1),color)};setPadding(0,dp(5),0,dp(5))},LinearLayout.LayoutParams(-1,-2))
            tile.addView(TextView(this).apply{text=when(z){0->"F";1->"C";2->"R";else->"?"};textSize=10f;gravity=Gravity.CENTER;setTextColor(zoneColor(z))},LinearLayout.LayoutParams(-1,-2))
            line.addView(tile,LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(1),0,dp(1),0)})
        }
        cell("$index",muted,.55f,11f)
        for(n in main)number(n,mainZones[n]?:-1,actual?.main?.contains(n)==true)
        cell("+",muted,.32f,12f,true)
        for(n in extra)number(n,extraZones[n]?:-1,actual?.extra?.contains(n)==true)
        if(hits!=null)cell(hits,if(hits in EuroCore.eligible)positive else muted,.95f,12f,true)
        root.addView(line,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(3)})
    }
    private fun euroCsv(rows:List<EuroDraw>){
        screen("EuroJackpot · CSV 50","euroCsv")
        label("${rows.first().date} — ${rows.last().date} · ${rows.size}/50",15,positive,true)
        button("Export CSV EuroJackpot"){save("EuroJackpot-active50.csv","text/csv",EuroCore.csv(rows))}
        for(d in rows.asReversed())label("${d.date} · ${d.main.joinToString(" ")} + ${d.extra.joinToString(" ")}",15)
    }
    private fun euroProtocol(){
        screen("EuroJackpot · configurații","euroProtocol")
        label("Protocol de referință EJ-OBS-01 · fix",16,positive,true)
        for((i,w) in EuroCore.windows.withIndex()){val model="EJ-0${i+1}";button("${if(store.euro.activeModel()==model)"✓ " else ""}$model · ${w.joinToString("+")} extrageri"){store.euro.setActiveModel(model);euroProtocol()}}
        label("50 extrageri active · 2500 candidați · 10 selecții și 10 controale / configurație · maximum 3 numere principale comune.",14,muted)
        label("Observer: 13 configurații per model, coeficienți 1,0 / 0,5 / 1,5. Cele 52 de teste rămân separate de rapoartele de referință.",14,muted)
        label("Modelul activ este editabil. Parametrii experimentali rămân fixați pentru comparații identice. Motorul LOTTO și setările sale nu sunt afectate.",13,muted)
    }
    private fun euroReports(offset:Int){
        screen("EuroJackpot · rapoarte datate","euroReports")
        val total=store.euro.count()
        label("$total runde evaluate · 4 modele de referință per rundă",16,positive,true)
        label("Rapoarte REF și rezultate din planurile salvate. Eticheta fiecărei runde indică momentul salvării.",13,muted)
        if(total==0)label("Actualizează o rundă reală pentru a crea primul raport.",14,muted)
        for(date in store.euro.page(offset))button("$date · 4 rapoarte REF"){euroReferenceRound(store.euro.detail(date),offset)}
        if(offset>0)button("‹ Mai recente"){euroReports((offset-25).coerceAtLeast(0))}
        if(offset+25<total)button("Mai vechi ›"){euroReports(offset+25)}
    }
    private fun euroReferenceRound(r:JSONObject,offset:Int){
        screen("EuroJackpot · ${r.getString("date")}","euroReferenceRound")
        button("Înapoi la rapoarte"){euroReports(offset)}
        val actual=EuroCore.parse(r.getString("actual")).single()
        label("Rezultat: ${actual.main.joinToString(" ")} + ${actual.extra.joinToString(" ")}",16,positive,true)
        label(store.euro.planLabel(r.getString("date")),13,muted,true)
        label("4 modele · 40 selecții verificate",16,positive,true)
        euroLegend()
        for(m in objects(r.getJSONArray("models"))){
            val t=objects(m.getJSONArray("trials")).single{it.getString("id")=="REF"}
            val h=ints(t.getJSONArray("hits")).map{it.toLong()}.toLongArray();val c=ints(t.getJSONArray("control")).map{it.toLong()}.toLongArray()
            label("${m.getString("id")} · ${ints(m.getJSONArray("windows")).joinToString("+")}",17,positive,true)
            euroRate("Model",h,positive);euroRate("Control aleatoriu",c,cold)
            euroSelectionRows(m,ObserverLedger.texts(t.getJSONArray("evidence")),actual)
            button("Raport detaliat · ${m.getString("id")}"){euroReferenceDetail(r,m,t,offset)}
        }
        button("Toate cele 52 de configurații Observer"){euroRound(r,offset)}
    }
    private fun euroReferenceDetail(r:JSONObject,m:JSONObject,t:JSONObject,offset:Int){
        screen("EuroJackpot · ${m.getString("id")} REF","euroReferenceDetail")
        button("Înapoi la rapoartele rundei"){euroReferenceRound(r,offset)}
        label("${r.getString("date")} · ${store.euro.planLabel(r.getString("date"))}",14,muted)
        val d=EuroCore.parse(r.getString("actual")).single()
        val mainZones=objects(m.getJSONArray("main")).associate{it.getInt("n") to it.getInt("zone")}
        val extraZones=objects(m.getJSONArray("extra")).associate{it.getInt("n") to it.getInt("zone")}
        label("Rezultat principal",14,positive,true);drawTiles(d.main,mainZones)
        label("Eurozahlen",14,positive,true);drawTiles(d.extra,extraZones)
        val h=ints(t.getJSONArray("hits")).map{it.toLong()}.toLongArray();val c=ints(t.getJSONArray("control")).map{it.toLong()}.toLongArray()
        euroRate("Model",h,positive);euroRate("Control aleatoriu",c,cold)
        euroCategories(h,c)
        label("Selecții istorice · 10",15,positive,true)
        for((i,x) in ObserverLedger.texts(t.getJSONArray("evidence")).withIndex()){val pair=x.substringBefore(" · ").split(" + ");val a=pair[0].split(" ").map{it.toInt()};val b=pair[1].split(" ").map{it.toInt()};label("${i+1}. ${x.substringAfter(" · ")}",14,positive,true);drawTiles(a,mainZones,d.main.toSet());drawTiles(b,extraZones,d.extra.toSet())}
        label("Control aleatoriu · 10",15,cold,true)
        for(x in ObserverLedger.texts(t.getJSONArray("controls")))label(x,13)
    }
    private fun euroEligible(h:LongArray)=EuroCore.categories.indices.filter{EuroCore.categories[it] in EuroCore.eligible}.sumOf{h[it]}
    private fun euroPercent(n:Long,total:Long)=if(total==0L)"—" else "%.1f%%".format(Locale.US,100.0*n/total)
    private fun euroRate(title:String,h:LongArray,color:Int){
        val total=h.sum();val n=euroEligible(h);label("$title · $n/$total eligibile · ${euroPercent(n,total)}",13,color,true)
        if(total>0){val bar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=1000;progress=(1000.0*n/total).toInt();progressTintList=ColorStateList.valueOf(color);progressBackgroundTintList=ColorStateList.valueOf(panel)};root.addView(bar,LinearLayout.LayoutParams(-1,dp(8)).apply{bottomMargin=dp(5)})}
    }
    private fun euroCategories(h:LongArray,c:LongArray){
        label("Categorii exacte · model / control",14,muted,true)
        for(i in EuroCore.categories.indices.reversed())if(EuroCore.categories[i] in EuroCore.eligible||h[i]>0L||c[i]>0L)label("${EuroCore.categories[i]} · ${h[i]} / ${c[i]}${if(EuroCore.categories[i] in EuroCore.eligible)" · eligibil" else ""}",13,if(h[i]>0L&&EuroCore.categories[i] in EuroCore.eligible)positive else muted)
    }
    private fun euroPerformance(a:Map<Pair<String,String>,Pair<LongArray,LongArray>>){
        screen("EuroJackpot · performanță","euroPerformance")
        label("Doar configurațiile REF · rezultate observate. Testele istorice și cele cu plan salvat sunt etichetate pe rundă. Procentele nu sunt probabilități viitoare.",13,muted)
        if(a.isEmpty()){label("Nu există runde evaluate.");return}
        val h=LongArray(18);val c=LongArray(18)
        for((k,v) in a)if(k.second=="REF")for(i in h.indices){h[i]+=v.first[i];c[i]+=v.second[i]}
        label("Global · 4 modele REF",18,positive,true);euroRate("Model",h,positive);euroRate("Control",c,cold);euroCategories(h,c)
        button("Compară cele patru modele"){euroComparison(a)}
    }
    private fun euroComparison(a:Map<Pair<String,String>,Pair<LongArray,LongArray>>){
        screen("EuroJackpot · comparație modele","euroComparison")
        label("Aceleași runde, configurațiile REF. Selecțiile modelelor se pot suprapune; nu sunt probe independente.",13,muted)
        if(a.isEmpty()){label("Nu există runde evaluate.");return}
        for((i,w) in EuroCore.windows.withIndex()){
            val model="EJ-0${i+1}";val v=a[model to "REF"]?:continue
            label("$model · ${w.joinToString("+")}",17,positive,true);euroRate("Model",v.first,positive);euroRate("Control",v.second,cold)
            button("Categorii · $model"){screen("EuroJackpot · $model","euroComparisonDetail");button("Înapoi la comparație"){euroComparison(a)};euroCategories(v.first,v.second)}
        }
        button("Observer · toate cele 52 de configurații"){euroObserver(0)}
    }
    private fun euroManual(){screen("EuroJackpot · extragere verificată","euroManual");val date=field("Data (AAAA-LL-ZZ)",EuroCore.next(store.euro.archive().last().date).toString());val main=field("5 numere principale (separate prin spații)","");val extra=field("2 Eurozahlen (separate prin spații)","");button("Validează și salvează"){val d=EuroDraw(LocalDate.parse(date.text.toString().trim()),main.text.toString().trim().split(Regex("\\s+")).map{it.toInt()}.sorted(),extra.text.toString().trim().split(Regex("\\s+")).map{it.toInt()}.sorted());task("Evaluare retrospectivă EuroJackpot",{cloudAfter{store.euro.merge(listOf(d))}}){r->euroActive();message(r)}};button("Înapoi"){euroHome()}}
    private fun euroAnalysis(rows:List<EuroDraw>,extra:Boolean){
        val group=if(extra)"Eurozahlen · 12" else "Principale · 50"
        screen("EuroJackpot · $group","euroAnalysis")
        for((i,ws) in EuroCore.windows.withIndex())button("EJ-0${i+1} · ${ws.joinToString("+")}"){
            screen("$group · ${ws.joinToString("+")}","euroRanks");button("Înapoi la ferestre"){euroAnalysis(rows,extra)}
            label("F = fierbinte",12,hot,true);label("C = cald",12,warm,true);label("R = rece",12,cold,true)
            for(a in EuroCore.analyze(rows,ws,extra).sortedWith(compareBy<EuroInfo>{it.rank}.thenBy{it.n}))label("${a.n} (${EuroCore.zone(a.zone)}) · rang ${a.rank} · F50 ${a.f50} · ferestre ${a.freq.joinToString("/")}",14,when(a.zone){0->hot;1->warm;else->cold})
        }
    }
    private fun euroObserver(offset:Int){screen("Observer · EuroJackpot","euroObserver");button("Înapoi la EuroJackpot"){euroHome()};val total=store.euro.count();label("$total runde · 52 configurații / rundă",16,positive,true);button("Statistici cumulative"){task("Totaluri EuroJackpot",{store.euro.totals()}){a->euroTotals(a)}};for(date in store.euro.page(offset))button("$date · 52 configurații"){euroRound(store.euro.detail(date),offset)};if(offset>0)button("Pagina precedentă"){euroObserver((offset-25).coerceAtLeast(0))};if(offset+25<total)button("Pagina următoare"){euroObserver(offset+25)};if(total==0)label("Prima înregistrare apare la următoarea extragere importată. Baza inițială nu este prezentată ca un test prospectiv.",14,muted)}
    private fun euroRound(r:JSONObject,offset:Int){
        screen("Observer EJ · ${r.getString("date")}","euroRound")
        button("Înapoi la istoric"){euroObserver(offset)}
        val actual=EuroCore.parse(r.getString("actual")).single()
        label("${actual.main.joinToString(" ")} + ${actual.extra.joinToString(" ")}",15,positive,true);label(store.euro.planLabel(r.getString("date")),13,muted)
        label("4 modele × 13 configurații · alege modelul",13,muted)
        for(m in objects(r.getJSONArray("models")))button("${m.getString("id")} · ${ints(m.getJSONArray("windows")).joinToString("+")}"){euroObserverModel(r,m,offset)}
    }
    private fun euroObserverModel(r:JSONObject,m:JSONObject,offset:Int){
        screen("Observer EJ · ${m.getString("id")}","euroModel")
        button("Înapoi la rundă"){euroRound(r,offset)}
        val d=EuroCore.parse(r.getString("actual")).single()
        val mainZones=objects(m.getJSONArray("main")).associate{it.getInt("n") to it.getInt("zone")}
        val extraZones=objects(m.getJSONArray("extra")).associate{it.getInt("n") to it.getInt("zone")}
        label("Rezultat · F/C/R din baza anterioară",14,positive,true);drawTiles(d.main,mainZones);drawTiles(d.extra,extraZones)
        for(t in objects(m.getJSONArray("trials"))){
            val h=ints(t.getJSONArray("hits")).map{it.toLong()}.toLongArray();val c=ints(t.getJSONArray("control")).map{it.toLong()}.toLongArray()
            button("${t.getString("id")} · ${euroEligible(h)}/10 · control ${euroEligible(c)}/10"){euroObserverTrial(r,m,t,offset)}
        }
    }
    private fun euroObserverTrial(r:JSONObject,m:JSONObject,t:JSONObject,offset:Int){
        screen("Observer EJ · ${t.getString("id")}","euroTrial")
        button("Înapoi la model"){euroObserverModel(r,m,offset)}
        label("${r.getString("date")} · ${m.getString("id")} · ${store.euro.planLabel(r.getString("date"))}",14,muted)
        val h=ints(t.getJSONArray("hits")).map{it.toLong()}.toLongArray();val c=ints(t.getJSONArray("control")).map{it.toLong()}.toLongArray()
        euroRate("Model",h,positive);euroRate("Control",c,cold);euroCategories(h,c)
        label("Selecții experimentale istorice",15,positive,true);for(x in ObserverLedger.texts(t.getJSONArray("evidence")))label(x,13)
        label("Control aleatoriu",15,cold,true);for(x in ObserverLedger.texts(t.getJSONArray("controls")))label(x,13)
    }
    private fun euroTotals(a:Map<Pair<String,String>,Pair<LongArray,LongArray>>){
        screen("Observer EJ · cumulativ","euroTotals");button("Înapoi la istoric"){euroObserver(0)}
        if(a.isEmpty()){label("Nu există evaluări încă",14,muted);return}
        label("Alege modelul · 13 configurații / model",14,muted)
        for((i,w) in EuroCore.windows.withIndex()){
            val model="EJ-0${i+1}"
            button("$model · ${w.joinToString("+")}"){euroTotalsModel(a,model)}
        }
    }
    private fun euroTotalsModel(a:Map<Pair<String,String>,Pair<LongArray,LongArray>>,model:String){
        screen("Observer EJ · $model","euroTotalsModel");button("Înapoi la modele"){euroTotals(a)}
        for((id,_) in EuroCore.variants){
            val v=a[model to id]?:continue
            label(id,16,positive,true);euroRate("Model",v.first,positive);euroRate("Control",v.second,cold)
            button("Categorii · $id"){screen("Observer EJ · $model · $id","euroTotalsTrial");button("Înapoi la configurații"){euroTotalsModel(a,model)};euroCategories(v.first,v.second)}
        }
    }
    private fun kenoHome(){
        val k=store.keno.kind();screen("KENO $k · 20/70","kenoHome");val rows=store.keno.archive();val model=store.keno.model()
        label("Bază activă: ${rows.size}/50 extrageri · ultima ${rows.last().date}",17,positive,true);label("Următoarea rundă: ${KenoCore.next(rows.last().date)} · Observer: ${store.keno.count()} runde",14,muted)
        label("TESTARE ȘI ANALIZĂ",13,muted,true);label("KENO $k · model activ $model",16,positive,true);button("Alege tip KENO 2–10"){kenoKindPicker{kenoHome()}}
        button("Pronostic virtual nou · model activ"){task("KENO · salvare plan",{store.keno.generatePlan()}){p->kenoPlan(p,model)}}
        button("Test virtual · toate cele 4 modele"){task("KENO · salvare plan",{store.keno.generatePlan()}){p->kenoPlan(p)}}
        button("Pronosticuri active · vezi toate"){kenoActive()};button("Frecvențe și ranguri F/C/R · 70"){kenoAnalysis(rows)}
        label("REZULTATE ȘI STATISTICI",13,muted,true);button("Bilanț financiar virtual · câștig / pierdere"){balanceHome("keno")};button("Rezultate / rapoarte datate · 4 modele"){kenoHistory(0,false)};button("Performanță · bare și procente"){kenoStatsPicker(false,false)};button("Statistici comparative · 4 modele"){kenoStatsPicker(true,false)};button("Observer · ${store.keno.count()} runde · 52 configurații"){kenoHistory(0,true)}
        label("BAZĂ DE DATE ȘI ACTUALIZARE",13,muted,true);button("Bază CSV · 50 extrageri"){kenoCsv(rows)};button("Actualizare online · o singură rundă"){kenoSync()};button("Import CSV · extrageri lipsă"){pick(105)};button("Adaugă extragere manual"){kenoManual()}
        label("CONFIGURAȚII ȘI VERIFICARE",13,muted,true);button("Setări algoritm · model activ"){kenoSettings()};button("Test motor și SQLite · izolat"){task("Test KENO",{store.keno.selfTest()}){r->screen("Rezultat test KENO","kenoTest");label(r,15,positive)}};button("Backup / Restore comun"){backup()}
        label("Testare virtuală. Fiecare tip KENO are propria bază de 50, planuri, actualizări și istoric. Niciun avantaj predictiv demonstrat.",12,muted)
    }
    private fun kenoKindPicker(done:()->Unit){val types=(2..10).toList();AlertDialog.Builder(this).setTitle("Tip KENO · număr de selecții").setItems(types.map{"KENO $it"}.toTypedArray()){_,i->try{store.keno.setKind(types[i]);done()}catch(e:Exception){message(e.message?:"Eroare")}}.show()}
    private fun kenoSettings(){screen("KENO · setări","kenoSettings");label("Tip: KENO ${store.keno.kind()} · model: ${store.keno.model()}",16,positive,true);button("Alege tip 2–10"){kenoKindPicker{kenoSettings()}};for((i,w) in KenoCore.windows.withIndex()){val m="KN-0${i+1}";button("$m · ${w.joinToString("+")}"){store.keno.setModel(m);kenoSettings()}};label("Protocol fix: 10 selecții, 2000 candidați, 52 configurații; max. ${KenoCore.overlap(store.keno.kind())} numere comune în interiorul unui model. Planul rundei nu se modifică după salvare.",14,muted)}
    private fun kenoActive(){val p=store.keno.activePlan();if(p!=null){kenoPlan(p);return};val last=store.keno.page(0).firstOrNull();if(last!=null)kenoRound(store.keno.detail(last))else message("Nu există un plan. Generează întâi testul virtual.")}
    private fun kenoSync(){val target=KenoCore.next(store.keno.archive().last().date).toString();task("KENO · actualizare",{cloudAfter{store.keno.online()}}){msg->if(store.keno.page(0).firstOrNull()==target)kenoRound(store.keno.detail(target))else kenoActive();message(msg)}}
    private fun kenoLegend(){label("F = fierbinte",12,hot,true);label("C = cald",12,warm,true);label("R = rece",12,cold,true);label("Verde = potrivire exactă. Zona rămâne cea din baza anterioară.",12,muted)}
    private fun kenoPlan(p:JSONObject,only:String?=null){screen("KENO · pronosticuri virtuale","kenoPlan");val k=p.getInt("kind");label("Runda ${p.getString("date")} · KENO $k · ${if(only==null)40 else 10} selecții",17,positive,true);label(store.keno.planLabel(p.getString("date"),p.getString("created")),13,muted);if(only!=null)button("Toate cele 4 modele · 40 selecții"){kenoPlan(p)};button("Actualizează și verifică rezultatul"){kenoSync()};kenoLegend();for(m in objects(p.getJSONObject("data").getJSONArray("models"))){if(only!=null&&m.getString("id")!=only)continue;val t=objects(m.getJSONArray("trials")).single{it.getString("id")=="REF"};label("${m.getString("id")} · ${ints(m.getJSONArray("windows")).joinToString("+")}",17,positive,true);kenoRows(m,t.getJSONArray("chosen"),k,null)};label("52 configurații fixate înainte de import. Planul nu este recalculat după rezultat.",12,muted)}
    private fun kenoRows(m:JSONObject,a:org.json.JSONArray,k:Int,d:KenoDraw?){val zones=objects(m.getJSONArray("info")).associate{it.getInt("n") to it.getInt("zone")};for(i in 0 until a.length()){val t=ints(a.getJSONArray(i));val hits=d?.let{q->t.count{it in q.balls}};val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setBackgroundColor(panel);setPadding(dp(1),dp(4),dp(1),dp(4))};fun cell(s:String,color:Int,weight:Float,size:Float,bold:Boolean=false){line.addView(TextView(this).apply{text=s;textSize=size;gravity=Gravity.CENTER;setTextColor(color);if(bold)setTypeface(null,Typeface.BOLD)},LinearLayout.LayoutParams(0,-2,weight))};cell("${i+1}",muted,.55f,10f);for(n in t){val z=zones[n]?:-1;val matched=d?.balls?.contains(n)==true;val color=if(matched)positive else zoneColor(z);val tile=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER};tile.addView(TextView(this).apply{text="%02d".format(n);textSize=if(k>=9)12f else 15f;gravity=Gravity.CENTER;setTextColor(color);setTypeface(null,Typeface.BOLD);background=android.graphics.drawable.GradientDrawable().apply{cornerRadius=dp(4).toFloat();setColor(if(matched)Color.rgb(33,81,62)else Color.rgb(45,58,68));setStroke(dp(1),color)};setPadding(0,dp(5),0,dp(5))},LinearLayout.LayoutParams(-1,-2));tile.addView(TextView(this).apply{text=KenoCore.zone(z);textSize=9f;gravity=Gravity.CENTER;setTextColor(zoneColor(z))},LinearLayout.LayoutParams(-1,-2));line.addView(tile,LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(1),0,dp(1),0)})};if(hits!=null)cell("$hits/$k",if(KenoCore.eligible(k,hits))positive else muted,1.05f,11f,true);root.addView(line,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(3)})}}
    private fun kenoH(t:JSONObject,key:String)=ints(t.getJSONArray(key)).map{it.toLong()}.toLongArray()
    private fun kenoRate(title:String,k:Int,h:LongArray,color:Int){val total=h.sum();val n=h.indices.filter{KenoCore.eligible(k,it)}.sumOf{h[it]};label("$title · $n/$total eligibile · ${euroPercent(n,total)}",13,color,true);if(total>0){val bar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=1000;progress=(1000.0*n/total).toInt();progressTintList=ColorStateList.valueOf(color);progressBackgroundTintList=ColorStateList.valueOf(panel)};root.addView(bar,LinearLayout.LayoutParams(-1,dp(8)).apply{bottomMargin=dp(5)})}}
    private fun kenoCategories(k:Int,h:LongArray,c:LongArray){label("Potriviri exacte · model / control",14,muted,true);for(i in k downTo 0)label("$i/$k · ${h[i]} / ${c[i]}${if(KenoCore.eligible(k,i))" · eligibil" else ""}",13,if(KenoCore.eligible(k,i)&&h[i]>0)positive else muted)}
    private fun kenoRound(r:JSONObject){screen("KENO · rezultat ${r.getString("date")}","kenoRound");val k=r.getInt("kind");val d=KenoCore.parse(r.getString("actual")).single();label("KENO $k · 40 selecții verificate",17,positive,true);label(d.balls.joinToString(" "),15,positive);label(store.keno.planLabel(r.getString("date"),r.getString("created")),13,muted);if(d.date==store.keno.archive().last().date)button("Generează planul rundei următoare"){task("KENO · plan",{store.keno.generatePlan()}){p->kenoPlan(p)}};kenoLegend();for(m in objects(r.getJSONArray("models"))){val t=objects(m.getJSONArray("trials")).single{it.getString("id")=="REF"};label("${m.getString("id")} · ${ints(m.getJSONArray("windows")).joinToString("+")}",17,positive,true);kenoRate("Model",k,kenoH(t,"hits"),positive);kenoRate("Control aleatoriu",k,kenoH(t,"control"),cold);kenoRows(m,t.getJSONArray("chosen"),k,d);button("Raport detaliat · ${m.getString("id")}"){kenoTrial(r,m,t,false)}};button("Toate cele 52 de configurații Observer"){kenoObserverRound(r)}}
    private fun kenoHistory(offset:Int,observer:Boolean){screen(if(observer)"Observer · KENO ${store.keno.kind()}" else "KENO ${store.keno.kind()} · rapoarte datate","kenoHistory");val total=store.keno.count();label("$total runde · 52 configurații / rundă",16,positive,true);if(observer)button("Statistici cumulative · tip KENO"){kenoStatsPicker(true,true)};for(date in store.keno.page(offset))button(date){val r=store.keno.detail(date);if(observer)kenoObserverRound(r)else kenoRound(r)};if(offset>0)button("Pagina precedentă"){kenoHistory((offset-25).coerceAtLeast(0),observer)};if(offset+25<total)button("Pagina următoare"){kenoHistory(offset+25,observer)};if(total==0)label("Nu există runde evaluate încă.",14,muted)}
    private fun kenoObserverRound(r:JSONObject){screen("Observer KENO · ${r.getString("date")}","kenoObserverRound");val k=r.getInt("kind");label("KENO $k · 4 modele × 13 configurații",16,positive,true);label(KenoCore.parse(r.getString("actual")).single().balls.joinToString(" "),14);label(store.keno.planLabel(r.getString("date"),r.getString("created")),13,muted);for(m in objects(r.getJSONArray("models")))button("${m.getString("id")} · ${ints(m.getJSONArray("windows")).joinToString("+")}"){kenoObserverModel(r,m)}}
    private fun kenoObserverModel(r:JSONObject,m:JSONObject){screen("Observer KENO · ${m.getString("id")}","kenoObserverModel");button("Înapoi la rundă"){kenoObserverRound(r)};val k=r.getInt("kind");val zones=objects(m.getJSONArray("info")).associate{it.getInt("n") to it.getInt("zone")};label("Rezultat · zone anterioare",15,positive,true);for(part in KenoCore.parse(r.getString("actual")).single().balls.chunked(5))drawTiles(part,zones);button("Toate cele 70 de numere · analiza salvată"){screen("Observer KENO · analiză anterioară","kenoObserverAnalysis");button("Înapoi la model"){kenoObserverModel(r,m)};for(a in objects(m.getJSONArray("info")).sortedWith(compareBy<JSONObject>{it.getDouble("rank")}.thenBy{it.getInt("n")}))label("${a.getInt("n")} (${KenoCore.zone(a.getInt("zone"))}) · rang ${a.getDouble("rank")} · F50 ${a.getInt("f50")} · Δ1 ${a.getDouble("v")} · Δ5 ${a.getDouble("v5")}",14,zoneColor(a.getInt("zone")))};for(t in objects(m.getJSONArray("trials"))){val h=kenoH(t,"hits");val c=kenoH(t,"control");button("${t.getString("id")} · ${h.indices.filter{KenoCore.eligible(k,it)}.sumOf{h[it]}}/10 · control ${c.indices.filter{KenoCore.eligible(k,it)}.sumOf{c[it]}}/10"){kenoTrial(r,m,t,true)}}}
    private fun kenoTrial(r:JSONObject,m:JSONObject,t:JSONObject,observer:Boolean){screen("KENO · ${m.getString("id")} · ${t.getString("id")}","kenoTrial");button("Înapoi"){if(observer)kenoObserverModel(r,m)else kenoRound(r)};val k=r.getInt("kind");val d=KenoCore.parse(r.getString("actual")).single();val h=kenoH(t,"hits");val c=kenoH(t,"control");kenoRate("Model",k,h,positive);kenoRate("Control",k,c,cold);kenoCategories(k,h,c);label("Selecții experimentale",15,positive,true);kenoRows(m,t.getJSONArray("chosen"),k,d);label("Control aleatoriu",15,cold,true);kenoRows(m,t.getJSONArray("controls"),k,d)}
    private fun kenoStatsPicker(compare:Boolean,observer:Boolean){screen("KENO · alege tipul statistic", "kenoStatsPicker");for(k in 2..10)button("KENO $k"){task("Statistici KENO $k",{store.keno.totals(k)}){a->kenoStats(k,a,compare,observer)}}}
    private fun kenoStats(k:Int,a:Map<Pair<String,String>,Pair<LongArray,LongArray>>,compare:Boolean,observer:Boolean){screen("KENO $k · ${if(observer)"Observer cumulativ" else if(compare)"comparație modele" else "performanță"}","kenoStats");label("Tipurile KENO sunt evaluate separat. Procente observate, nu șanse viitoare.",13,muted);if(a.isEmpty()){label("Nu există runde evaluate pentru KENO $k.");return};if(!compare){val h=LongArray(k+1);val c=LongArray(k+1);for((key,v) in a)if(key.second=="REF")for(i in 0..k){h[i]+=v.first[i];c[i]+=v.second[i]};kenoRate("Global · 4 modele REF",k,h,positive);kenoRate("Control",k,c,cold);kenoCategories(k,h,c)};for((i,w) in KenoCore.windows.withIndex()){val m="KN-0${i+1}";val v=a[m to "REF"]?:continue;label("$m · ${w.joinToString("+")}",17,positive,true);kenoRate("Model",k,v.first,positive);kenoRate("Control",k,v.second,cold);button(if(observer)"13 configurații · $m" else "Categorii · $m"){screen("KENO $k · $m","kenoStatsModel");button("Înapoi"){kenoStats(k,a,compare,observer)};for((id,_) in if(observer)KenoCore.variants else KenoCore.variants.take(1)){val q=a[m to id]?:continue;label(id,16,positive,true);kenoRate("Model",k,q.first,positive);kenoRate("Control",k,q.second,cold);kenoCategories(k,q.first,q.second)}}}}
    private fun kenoCsv(rows:List<KenoDraw>){screen("KENO ${store.keno.kind()} · CSV 50","kenoCsv");button("Export CSV KENO"){save("KENO-${store.keno.kind()}-active50.csv","text/csv",KenoCore.csv(rows))};for(d in rows.asReversed()){label(d.date.toString(),15,positive,true);label(d.balls.joinToString(" "),14)}}
    private fun kenoAnalysis(rows:List<KenoDraw>){screen("KENO · frecvențe și ranguri","kenoAnalysis");for((i,w) in KenoCore.windows.withIndex())button("KN-0${i+1} · ${w.joinToString("+")}"){screen("KENO · ${w.joinToString("+")}","kenoRanks");button("Înapoi la ferestre"){kenoAnalysis(rows)};for(a in KenoCore.analyze(rows,w).sortedWith(compareBy<KenoInfo>{it.rank}.thenBy{it.n}))label("${a.n} (${KenoCore.zone(a.zone)}) · rang ${a.rank} · F50 ${a.f50} · ferestre ${a.freq.joinToString("/")}",14,zoneColor(a.zone))}}
    private fun kenoManual(){screen("KENO · extragere verificată","kenoManual");val date=field("Data AAAA-LL-ZZ",KenoCore.next(store.keno.archive().last().date).toString());val nums=field("20 numere separate prin spații","");button("Validează și salvează"){val d=KenoDraw(LocalDate.parse(date.text.toString().trim()),nums.text.toString().trim().split(Regex("[,;\\s]+")).map{it.toInt()}.sorted());task("Evaluare KENO",{cloudAfter{store.keno.merge(listOf(d))}}){r->kenoActive();message(r)}}}

    private fun home(){
        screen("NeuroProbability DE · V7.5.1","home")
        label("ALEGE JOCUL",14,muted,true)
        button("LOTTO 6aus49 · 6/49 + SZ"){lottoHome()}
        button("EuroJackpot · 5/50 + 2/12"){euroHome()}
        button("KENO · 20/70 · tipuri 2–10"){kenoHome()}
        label("DATE ȘI SIGURANȚĂ",14,muted,true)
        button("Backup / Restore comun"){backup()}
        button("Cloud Backup · GitHub privat"){cloudHome()}
        button("Setări sunete · ${if(uiAudio.enabled()) "PORNITE" else "OPRITE"}"){audioSettings()}
        label("Fiecare joc are propriul CSV, propriile statistici și propriul Observer. Testare virtuală.",13,muted)
    }
    private fun <T> cloudAfter(work:()->T):T {
        val r=work()
        cloud.automaticSave(store)?.let{status->runOnUiThread{if(!isDestroyed)Toast.makeText(this,status,Toast.LENGTH_LONG).show()}}
        return r
    }
    private fun <T> cloudTask(title:String,work:()->T,done:(T)->Unit){task(title,{try{work()}catch(e:Exception){val msg=cloud.errorText(e);cloud.status(msg);throw IllegalStateException(msg)}catch(_:OutOfMemoryError){throw IllegalStateException("Backup prea mare pentru memoria disponibilă")}},done)}
    private fun cloudHome(){
        screen("Cloud Backup · GitHub privat","cloud")
        label(CloudBackup.REPO,14,muted,true)
        label(if(cloud.configured())"Token configurat local" else "Neconectat",16,if(cloud.configured())positive else warm,true)
        label("Ultima copie verificată: ${cloud.lastSuccess()}\n${cloud.status()}",14,muted)
        val names=listOf("observer-v1.db","eurojackpot-v1.db","keno-v1.db")
        for(n in names){val f=getDatabasePath(n);val size=listOf(f,java.io.File(f.path+"-wal"),java.io.File(f.path+"-shm"),java.io.File(f.path+"-journal")).sumOf{it.length()};label("$n · ${String.format(Locale.ROOT,"%.2f",size/1048576.0)} MiB",12,muted)}
        button("Test backup local · fără modificări"){cloudTask("Test backup local",{cloud.selfTest()}){r->cloudHome();message(r)}}
        button("Configurează / schimbă tokenul"){cloudToken()}
        if(cloud.configured()){
            button("Backup manual acum"){AlertDialog.Builder(this).setTitle("Salvare în GitHub privat").setMessage("Se transmit numai segmentele noi sau modificate. Se păstrează ultimele 5 indexuri de restaurare, plus arhivele istorice. Pe un telefon nou, restaurează întâi cea mai recentă copie.").setNegativeButton("Anulează",null).setPositiveButton("Salvează"){_,_->cloudTask("Cloud Backup · salvare",{cloud.uploadIncremental(store)}){r->cloudHome();message(r)}}.show()}
            button("Copii externe · restaurare"){cloudTask("Cloud Backup · listă",{cloud.list()}){a->cloudCopies(a)}}
            button("Backup automat · ${if(cloud.automatic()) "PORNIT" else "OPRIT"}"){
                if(cloud.automatic()){cloud.setAutomatic(false);cloudHome()}else AlertDialog.Builder(this).setMessage("Activează după ce ai verificat o copie manuală și ai restaurat istoricul dacă acesta este un telefon nou. Backup după actualizări/importuri reușite, cu aplicația deschisă. Ultimele 5 indexuri sunt păstrate; segmentele istorice nu se șterg.").setNegativeButton("Anulează",null).setPositiveButton("Activează"){_,_->cloud.setAutomatic(true);cloudHome()}.show()
            }
            button("Deconectează tokenul local"){AlertDialog.Builder(this).setMessage("Șterge doar autorizația locală. Copiile din GitHub nu sunt șterse.").setNegativeButton("Anulează",null).setPositiveButton("Deconectează"){_,_->cloud.disconnect();cloudHome()}.show()}
        }
        label("Backup incremental comprimat pe joc, tip KENO și lună. Include istoricul Observer și planurile celor trei jocuri, toate tipurile KENO. Nu include tokenul sau cheia APK. Nu se salvează în GitHub dacă repository-ul nu este privat. Limite per segment: 16 MiB comprimat / 24 MiB JSON; fără limita anterioară pentru întregul istoric. Exportul manual rămâne disponibil.",13,muted)
    }
    private fun cloudToken(){
        val input=EditText(this).apply{inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;setSingleLine(true);isSaveEnabled=false;importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO;hint="github_pat_…"}
        AlertDialog.Builder(this).setTitle("Token GitHub fine-grained").setMessage("Lipește tokenul numai aici. Contents: Read and write, exclusiv repository-ul de backup.").setView(input).setNegativeButton("Anulează",null).setPositiveButton("Verifică și salvează"){_,_->val value=input.text.toString();input.text.clear();cloudTask("Cloud Backup · autorizare",{cloud.saveToken(value)}){cloudHome();message("Conectat. Verifică întâi lista copiilor externe.")}}.show()
    }
    private fun cloudCopies(a:List<CloudBackup.Copy>){
        screen("Cloud Backup · copii externe","cloud");button("Înapoi la Cloud Backup"){cloudHome()}
        if(a.isEmpty())label("Nu există încă nicio copie externă.",15,muted)
        for(c in a){button("${c.created} · ${if(c.incremental) "Incremental · index" else "V7.5 complet"} · ${c.size/1024} KiB"){AlertDialog.Builder(this).setTitle("Restaurare backup") .setMessage("Combină copia din ${c.created} cu datele locale. Toate segmentele sunt verificate înainte de import. Restaurarea nu este atomică între jocuri; dacă se întrerupe, reia aceeași copie. Copia GitHub nu este modificată.").setNegativeButton("Anulează",null).setPositiveButton("Restaurează"){_,_->cloudTask("Cloud Backup · restaurare",{cloud.restoreCopy(c,store)}){r->cloudHome();message(r)}}.show()}}
    }
    private fun audioSettings(){
        screen("Sunete și navigare","backup")
        label("Sunete multimedia scurte. Ridică volumul media cu butoanele telefonului. Modul silențios și vibrații opresc semnalele.",14,muted)
        label(uiAudio.status(),14,positive,true)
        button(if(uiAudio.enabled())"Oprește sunetele" else "Pornește sunetele"){uiAudio.setEnabled(!uiAudio.enabled());audioSettings()}
        button("Test sunet LOTTO"){message(uiAudio.play("lotto"))}
        button("Test sunet EuroJackpot"){message(uiAudio.play("euro"))}
        button("Test sunet KENO"){message(uiAudio.play("keno"))}
        button("Verifică volumul multimedia"){audioSettings()}
        label("Sunetele sunt numai pentru navigare și comenzi, nu pentru rezultatele jocurilor.",13,muted)
    }
    private fun lottoHome(){screen("LOTTO 6aus49","lottoHome");val rows=store.archive();val next=DrawArchive.next(rows.last().date);val c=store.getConfig(store.activeModel());label("Bază activă: ${rows.size}/50 extrageri\n${rows.first().date} – ${rows.last().date}",17,positive,true);label("Următoarea țintă: $next\n${modelLabel(c)}",15);if(!java.time.Instant.now().isBefore(cutoff(next)))label("Runda lipsește din CSV. Poți genera acum; raportul va fi retrospectiv, nu prospectiv.",14,hot,true);label("TESTARE ȘI ANALIZĂ",13,muted,true);button("Pronostic virtual nou · model activ"){generate(listOf(c))};button("Test virtual · toate cele 4 modele"){generate(Config.presets.map{store.getConfig(it.model)})};button("Pronosticuri active · vezi toate"){activeForecasts()};button("Frecvențe și analiză 49 numere"){analysis()};button("Superzahl · frecvențe și clasament"){szAnalysis()};label("REZULTATE ȘI STATISTICI",13,muted,true);button("Bilanț financiar virtual · câștig / pierdere"){balanceHome("lotto")};button("Rezultate / rapoarte datate"){results()};button("Performanță · bare și procente"){performancePage()};button("Statistici comparative"){statistics()};button("Observer · Bază de evaluare"){observer()};label("BAZĂ DE DATE ȘI ACTUALIZARE",13,muted,true);button("Bază CSV · 50 extrageri"){archive()};button("Actualizare online acum"){sync(false)};button("Ultima actualizare · detalii"){screen("LOTTO · ultima actualizare","lottoSyncStatus");label(store.status(),14)};button("Adaugă extragere manual"){manual()};button("Test sincronizare · baza inițială"){task("Test sincronizare",{store.syncTest()}){r->screen("Test sincronizare","syncTest");label(r)}};label("CONFIGURAȚII ȘI VERIFICARE",13,muted,true);button("Setări algoritm"){settings()};button("Backup / Restore / Export"){backup()};label("Modele exploratorii. Niciun avantaj predictiv demonstrat; nu sunt recomandări de joc. Superzahl are modul separat; scorurile sunt experimentale, nu probabilități.",12,muted)}
    private fun balanceTitle(game:String)=when(game){"lotto"->"LOTTO 6aus49";"euro"->"EuroJackpot";else->"KENO ${store.keno.kind()}"}
    private fun balanceHome(game:String,offset:Int=0){
        screen("${balanceTitle(game)} · bilanț virtual",game+"Balance")
        label("SIMULARE ISTORICĂ · fără bani reali",13,muted,true)
        label("Miză de referință: ${BalanceCore.money(BalanceCore.stakes.getValue(game))} / combinație. Fără taxa de bilet și jocuri suplimentare.",14,muted)
        val total=balance.count(game);label("$total date verificate",16,positive,true)
        button("Total cumulat · câștig și pierdere"){task("Calcul totaluri istorice",{balance.cumulative(game)}){a->balanceCumulative(game,a)}}
        for(date in balance.page(game,offset))button("${BalanceCore.dateLabel(date)} · bilanțul rundei"){balanceOpen(game,date,offset)}
        if(total==0)label("Nu există rapoarte verificate încă.",14,muted)
        if(offset>0)button("‹ Mai recente"){balanceHome(game,(offset-25).coerceAtLeast(0))}
        if(offset+25<total)button("Mai vechi ›"){balanceHome(game,offset+25)}
        label("La deschiderea unei date se citesc rezultatele existente. Pentru LOTTO și EuroJackpot, cotele istorice se descarcă atunci când nu sunt disponibile local. La KENO se folosește tipul salvat în rundă, nu tipul selectat astăzi.",12,muted)
    }
    private fun balanceOpen(game:String,date:String,offset:Int){task("Bilanț ${BalanceCore.dateLabel(date)}",{balance.round(game,date,true)}){r->balanceRound(r,offset)}}
    private fun balanceAmounts(a:BalanceCore.Line){
        label("Miză virtuală: ${BalanceCore.money(a.cost)}",16,fg,true)
        if(a.complete){label("Încasări: ${BalanceCore.money(a.received)}",16,fg,true);val net=requireNotNull(a.net);label("${if(net<0)"PIERDERE" else if(net>0)"CÂȘTIG NET" else "EGAL"}: ${BalanceCore.money(net)}",19,if(net<0)hot else if(net>0)positive else muted,true)}
        else{label("Încasări confirmate parțial: ${BalanceCore.money(a.received)}",15,muted);label("Bilanț nefinalizat · ${a.missing.entries.joinToString(" · "){"${it.key}: ${it.value}"}}",15,warm,true)}
    }
    private fun balanceRound(r:BalanceReader.Round,offset:Int){
        screen("${r.title} · ${BalanceCore.dateLabel(r.date)}",r.game+"BalanceRound")
        button("Înapoi la date"){balanceHome(r.game,offset)}
        label("TOTAL · ${r.count} combinații virtuale",18,positive,true);balanceAmounts(r.total)
        label(r.timing,12,muted);label("Sursa cotelor: ${r.source}",12,muted)
        label("PE MODELE",13,muted,true)
        for(i in r.models.indices){val m=r.models[i];val a=r.lines[i];label("${m.name} · ${m.count} combinații",16,positive,true);label(if(m.categories.isEmpty())"Fără categorie premiată" else m.categories.entries.joinToString(" · "){"${it.value} × ${it.key}"},13,muted);balanceAmounts(a)}
        if(!r.total.complete&&r.game!="keno")button("Reîncearcă preluarea cotelor"){balanceOpen(r.game,r.date,offset)}
        if(!r.total.complete&&r.game=="keno")label("Premiile maxime KENO 9 și 10 pot varia; este necesară cota publicată pentru data exactă.",13,warm)
        label("Toate sumele sunt ipotetice, înainte de taxe. Combinațiile identice din modele diferite sunt numărate separat, ca participări distincte. Nu se includ celelalte configurații Observer sau controlul aleatoriu. Cotele publicate nu modelează schimbarea împărțirii unui premiu dacă s-ar fi adăugat noi câștigători.",12,muted)
    }
    private fun balanceCumulative(game:String,a:List<BalanceReader.Acc>){
        screen("${balanceTitle(game)} · total cumulat",game+"BalanceTotal");button("Înapoi la date"){balanceHome(game)}
        if(a.isEmpty())label("Nu există runde verificate.",14,muted)
        for(x in a){label(x.title,18,positive,true);label("${x.rounds} runde cu bilanț complet · ${x.pending} nefinalizate",14,muted);if(x.rounds>0)balanceAmounts(BalanceCore.Line(x.cost,x.received,emptyMap())) else label("Nu există încă un bilanț complet.",14,muted);if(x.pending>0)label("Mize neincluse în total: ${BalanceCore.money(x.pendingCost)}. Deschide datele individuale pentru a descărca eventualele cote lipsă.",13,warm)}
        label("Totalul include numai runde cu bilanț complet, pe baza rapoartelor deja salvate; nu reprezintă un avantaj predictiv. KENO afișează numai tipul activ. Taxele de bilet nu sunt incluse.",12,muted)
    }
    private fun <T> task(title:String,work:()->T,done:(T)->Unit){if(busy)return;busy=true;screen(title,"busy");label("Calcul / actualizare în curs…",16,muted);worker.execute{try{val r=work();runOnUiThread{if(!isDestroyed){busy=false;try{done(r)}catch(e:Exception){returnToSection();message(e.message?:"Eroare")}}}}catch(e:Exception){runOnUiThread{if(!isDestroyed){busy=false;returnToSection();message(e.message?:"Eroare")}}}}}
    private fun generate(cs:List<Config>){
        if(busy)return
        busy=true;screen("Generare live · NP-RANK-05","busy")
        label("Calcul real, fără întârzieri artificiale. Rapoartele existente sunt recuperate, nu regenerate.",13,muted)
        val stage=label("Validare bază…",15,fg,true)
        val bar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=1;progress=0;progressTintList=ColorStateList.valueOf(positive)}
        root.addView(bar,LinearLayout.LayoutParams(-1,dp(12)))
        val modelLines=cs.map{label("${it.model} [${it.windows.joinToString("+")}] · în așteptare",14,muted)}
        worker.execute{
            val started=android.os.SystemClock.elapsedRealtimeNanos();val reports=mutableListOf<JSONObject>();val summaries=mutableListOf<String>()
            try{
                for((index,c) in cs.withIndex()){
                    val start=android.os.SystemClock.elapsedRealtimeNanos();var cached=false;var lastStage="";var lastUi=0L
                    val complete=linkedMapOf<String,GenerationStep>()
                    val report=store.generate(c){event->
                        complete[event.stage]=event
                        if(event.stage=="Recuperat din memoria locală")cached=true
                        val now=android.os.SystemClock.elapsedRealtime()
                        if(event.stage!=lastStage||event.done==event.total||now-lastUi>=70){
                            lastStage=event.stage;lastUi=now
                            runOnUiThread{if(!isDestroyed){stage.text="${c.model} · ${event.stage}\n${event.done}/${event.total}";bar.max=event.total.coerceAtLeast(1);bar.progress=event.done;modelLines[index].text="${c.model} · ${event.stage} ${event.done}/${event.total}"}}
                        }
                    }
                    reports.add(report)
                    val ms=(android.os.SystemClock.elapsedRealtimeNanos()-start)/1_000_000.0
                    val count=report.getJSONArray("tickets").length()
                    val title="${c.model} [${c.windows.joinToString("+")}]"
                    val elapsed="%.1f ms".format(Locale.US,ms)
                    val summary=if(cached)"$title · 6/49 din memorie · $count combinații · $elapsed (fără recalcularea celor 6 numere)" else {
                        val checked=complete.getValue("Validare bază activă").done
                        val numbers=complete.getValue("Analiză și scoruri pentru numere").done
                        val candidates=complete.getValue("Model statistic · candidați unici").done
                        val selected=complete.getValue("Model statistic · selecție cu suprapunere limitată").done
                        val controls=complete.getValue("Control aleatoriu · selecție cu suprapunere limitată").done
                        "$title · calculat live · $elapsed\nBază $checked/50 · analiză $numbers/49 · $candidates candidați · $selected selectate · $controls control · salvat"
                    }
                    val szNote=when{complete["Superzahl · distribuție pe combinații"]?.done==count->"SZ calculat live · $count/$count";report.has("sz")->"SZ din memoria locală";else->"SZ indisponibil (date incomplete sau raport vechi)"}
                    val fullSummary="$summary\n$szNote";summaries.add(fullSummary);runOnUiThread{if(!isDestroyed){modelLines[index].text=fullSummary;modelLines[index].setTextColor(positive)}}
                }
                val elapsed=(android.os.SystemClock.elapsedRealtimeNanos()-started)/1_000_000.0
                val summary="GENERARE FINALIZATĂ · %.1f ms".format(Locale.US,elapsed)+"\n"+summaries.joinToString("\n\n")
                runOnUiThread{if(!isDestroyed){busy=false;if(reports.size==1)detail(reports.single(),summary)else activeForecasts(summary)}}
            }catch(e:Exception){runOnUiThread{if(!isDestroyed){busy=false;screen("Generare întreruptă","generationError");summaries.forEach{label(it,13,positive)};label(e.message?:"Eroare",15,hot);button("Pronosticuri salvate"){activeForecasts()}}}}
        }
    }
    private fun sync(automatic:Boolean){if(automatic||busy)return;task("Actualizare online",{cloudAfter{store.online()}}){r->if(store.forecasts().isNotEmpty())activeForecasts() else lottoHome();message(r.message)}}
    private fun analysis(){val c=store.getConfig(store.activeModel());val rows=store.archive();val a=RankEngine.analyze(rows,c);screen("Frecvențe și clasament","analysis");label("${rows.first().date} – ${rows.last().date} · ${rows.size}/50\n${modelLabel(c)}",14,muted);button("Schimbă modelul"){modelPicker("Alege configurația"){store.setActive(it);analysis()}};numberTable(a,c.windows)}
    private fun numberTable(a:List<NumberInfo>,ws:List<Int>){label("FIERBINȚI 1–16",14,hot,true);label("CALDE 17–33",14,warm,true);label("RECI 34–49",14,cold,true);label("↑ urcare / ↓ coborâre / = stabil; Δ1 și Δ5 = deplasare în rang; F50 = apariții în 50; scorul nu este o probabilitate.",12,muted);label("Ferestre: ${ws.joinToString(" / ")}",13,muted)
        for(z in 0..2){label(listOf("Fierbinți","Calde","Reci")[z],18,listOf(hot,warm,cold)[z],true);for(n in a.filter{it.zone==z}.sortedWith(compareBy<NumberInfo>{it.rank}.thenBy{it.number})){val arrow=if(n.velocity>.5)"↑" else if(n.velocity<-.5)"↓" else "=";val row=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(panel);setPadding(dp(10),dp(7),dp(10),dp(7))};row.addView(TextView(this).apply{text="%02d    %s    Rang %.1f    Scor %+.2f".format(Locale.US,n.number,arrow,n.rank,n.score);textSize=16f;setTextColor(listOf(hot,warm,cold)[z]);setTypeface(null,Typeface.BOLD)});row.addView(TextView(this).apply{text="F ${n.frequency.joinToString(" / ")}    F50 ${n.frequency50}    Δ1 %+.1f    Δ5 %+.1f".format(Locale.US,n.velocity,n.trajectory);textSize=13f;setTextColor(fg)});root.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(4)})}}
    }
    private fun zoneLetter(z:Int)=when(z){0->"F";1->"C";2->"R";else->"?"}
    private fun szAnalysis(){
        val c=store.getConfig(store.activeModel());val rows=store.archive();screen("Superzahl · analiză separată","szAnalysis");label("${c.model} · ${c.windows.joinToString("+")} · ${rows.first().date} – ${rows.last().date}",14,muted)
        button("Schimbă modelul"){modelPicker("Alege configurația"){store.setActive(it);szAnalysis()}}
        label("3 fierbinți · 4 calde · 3 reci; scor descriptiv, nu probabilitate. Egalitățile de rang sunt departajate numeric pentru culoare.",13,muted)
        val known=rows.count{it.sz!=null};if(known!=50){label("SZ indisponibil: $known/50 valori cunoscute. Completează rezultatele oficiale.",14,warm);return}
        val a=SzEngine.analyze(rows,c.windows);for(d in a.sortedWith(compareBy<SzDigit>{it.zone}.thenBy{it.rank}.thenBy{it.digit})){
            label("SZ ${d.digit} · ${zoneLetter(d.zone)} · rang %.1f · Δ5 %+.1f".format(Locale.US,d.rank,d.delta5),16,zoneColor(d.zone),true)
            label("Frecvențe ${d.frequencies.joinToString(" / ")} · F50 ${d.f50} · scor %.3f".format(Locale.US,d.score),13,muted)
        }
        label("Țintă: ${DrawArchive.next(rows.last().date)} · limita SZ cerută: ${store.szCap()} per model. Asocierile F/C/R și ziua extragerii sunt bonusuri mici, numai dacă există suficiente observații. Pentru o fereastră de 50, rangul anterior pe 5 runde este trunchiat în baza actuală, fără rânduri mai vechi.",13,muted)
    }
    private fun archive(){
        screen("Bază activă · 50","archive");val rows=store.archive();val model=archiveModel?:store.activeModel();val c=Config.presets.first{it.model==model}
        label("${rows.size}/50 · ${rows.first().date} – ${rows.last().date}\nDoar aceste rânduri intră în motor. Superzahl separat.",14,muted)
        button("Model de referință: ${c.model} · ${c.windows.joinToString("+")} (standard)"){val opts=Config.presets.map{"${it.model} · ${it.windows.joinToString("+")}"}.toTypedArray();AlertDialog.Builder(this).setTitle("Clasificare CSV · preset standard").setItems(opts){_,i->archiveModel=Config.presets[i].model;archive()}.show()}
        button(if(archiveCurrent)"Culori: clasificare CURENTĂ · schimbă" else "Culori: ÎNAINTEA extragerii · schimbă"){archiveCurrent=!archiveCurrent;archive()}
        label("F = fierbinte",12,hot,true);label("C = cald",12,warm,true);label("R = rece",12,cold,true)
        val historical=store.archiveZones(rows,model);val current=if(archiveCurrent)RankEngine.analyze(rows,c).associate{it.number to it.zone}else emptyMap()
        val szHistorical=store.archiveSzZones(rows,model);val szCurrent=if(archiveCurrent&&rows.all{it.sz!=null})SzEngine.analyze(rows,c.windows).associate{it.digit to it.zone}else emptyMap()
        if(archiveCurrent)label("Toate culorile sunt cele ale clasamentului actual, calculat din CSV-ul de azi. NU sunt categoriile istorice.",13,warm,true)
        else label("Culori calculate exclusiv din 50 de extrageri anterioare fiecărui rezultat. Gri / ? = analiză istorică indisponibilă. Nu reconstruim dintr-o bază incompletă.",13,muted)
        val available=if(archiveCurrent)rows.size else historical.size
        val totals=IntArray(3);for(d in rows){val z=if(archiveCurrent)d.balls.sorted().map{current.getValue(it)} else historical[d.date];z?.forEach{totals[it]++}}
        label("$available/50 rânduri clasificate · ${totals.sum()} numere",14,positive,true);if(available>0)zoneSummary(totals.toList())
        button("Actualizare online"){sync(false)};button("Adăugare manuală"){manual()};button("Import CSV"){pick(101)};button("Export CSV (exact 50)"){save("NeuroProbability-active50.csv","text/csv",DrawArchive.csv(rows))}
        for(d in rows.asReversed()){
            val balls=d.balls.sorted();val saved=historical[d.date];val zones=if(archiveCurrent)current else saved?.let{balls.zip(it).toMap()}?:emptyMap()
            label("${d.date}",15,fg,true);drawTiles(balls,zones)
            val szZone=if(archiveCurrent)d.sz?.let{szCurrent[it]} else szHistorical[d.date]
            label("SZ ${d.sz?:"—"} · ${zoneLetter(szZone?:-1)}",14,zoneColor(szZone?:-1),true)
            if(zones.isEmpty())label("Categorie istorică indisponibilă",12,muted)else zoneSummary(zoneCounts(balls,zones))
        }
    }
    private fun manual(){screen("Adaugă extragere","manual");val date=field("Data (AAAA-LL-ZZ)",DrawArchive.next(store.archive().last().date).toString());val nums=field("Cele 6 numere (spațiu sau virgulă)","");val sz=field("Superzahl (opțional, 0–9)","");button("Verifică și salvează"){val d=Draw(LocalDate.parse(date.text.toString().trim()),nums.text.toString().trim().split(Regex("[,;\\s]+")).map{it.toInt()}.sorted(),sz.text.toString().trim().takeIf{it.isNotBlank()}?.toInt());require(d.date>=LocalDate.of(2023,1,18));val active=store.archive();val pending=store.forecasts().any{it.getString("target")==d.date.toString()&&(!it.has("result")||(it.has("sz")&&szActual(it.optJSONObject("result"))==null))};require(d.date.dayOfWeek in listOf(java.time.DayOfWeek.WEDNESDAY,java.time.DayOfWeek.SATURDAY)){"Data trebuie să fie miercuri sau sâmbătă"};require(d.date==DrawArchive.next(active.last().date)||d.date in active.first().date..active.last().date||pending){"Adaugă întâi extragerile lipsă, în ordine."};task("LOTTO · import",{cloudAfter{store.merge(listOf(d))}}){r->lottoHome();message(r.message)}}}
    private fun results(){screen("Rapoarte datate","results");val a=store.forecasts().sortedWith(compareByDescending<JSONObject>{it.getString("target")}.thenBy{it.getString("variant")});label("${a.size} pronosticuri salvate · fiecare cu configurația și analiza proprie. Istoricul nu este citit de motor.",14,muted);if(a.isEmpty())label("Nu există încă pronosticuri.");for(f in a){val r=f.optJSONObject("result");val hist=r?.let{ints(it.getJSONArray("hist"))};val state=if(hist!=null)"0:${hist[0]} · 1:${hist[1]} · 2:${hist[2]} · 3:${hist[3]} · 4:${hist[4]} · 5:${hist[5]} · 6:${hist[6]}" else if(LocalDate.parse(f.getString("target")).isBefore(store.archive().last().date))"Rezultat lipsă – import necesar" else "Așteaptă extragerea";button("${f.getString("target")} · ${f.getString("variant")}${if(isProspective(f))"" else " · retrospectiv"}\n$state"){detail(f)}}}
    private fun zoneColor(z:Int)=when(z){0->hot;1->warm;2->cold;else->muted}
    private fun zoneLegend(){
        label("Clasificare la generare: F = fierbinte",12,hot,true)
        label("C = cald",12,warm,true);label("R = rece",12,cold,true)
        label("După extragere: fundal verde = exact, gri = restul. Litera și conturul păstrează zona inițială; numai potrivirile exacte contează. SZ este separat de scorul /6. Scor % = indice intern 6/49, NU probabilitate de reușită. Scorul nu include SZ.",12,muted)
    }
    private fun drawTiles(balls:List<Int>,zones:Map<Int,Int>,matched:Set<Int> = emptySet()){
        val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setBackgroundColor(panel);setPadding(dp(4),dp(7),dp(4),dp(7))}
        for(n in balls){val z=zones[n]?:-1;val color=if(n in matched)positive else zoneColor(z);val tile=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(dp(1),0,dp(1),0)}
            tile.addView(TextView(this).apply{text="%02d".format(n);textSize=16f;gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD);setTextColor(color);setPadding(0,dp(6),0,dp(6));background=android.graphics.drawable.GradientDrawable().apply{cornerRadius=dp(10).toFloat();setColor(Color.rgb(45,58,68));setStroke(dp(1),color)}},LinearLayout.LayoutParams(-1,-2))
            tile.addView(TextView(this).apply{text=when(z){0->"F";1->"C";2->"R";else->"?"};textSize=11f;gravity=Gravity.CENTER;setTextColor(color);setTypeface(null,Typeface.BOLD)},LinearLayout.LayoutParams(-1,-2));line.addView(tile,LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(2),0,dp(2),0)})
        };root.addView(line,LinearLayout.LayoutParams(-1,-2))
    }
    private fun zoneSummary(counts:List<Int>,title:String="Structură"){
        val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(0,dp(5),0,dp(8))}
        row.addView(TextView(this).apply{text="$title: ";textSize=12f;setTextColor(muted)},LinearLayout.LayoutParams(0,-2,1f))
        for(z in 0..2)row.addView(TextView(this).apply{text="${counts[z]}${listOf("F","C","R")[z]}";textSize=14f;gravity=Gravity.CENTER;setTextColor(zoneColor(z));setTypeface(null,Typeface.BOLD)},LinearLayout.LayoutParams(0,-2,.55f));root.addView(row)
    }
    private fun reportZones(f:JSONObject)=objects(f.getJSONArray("numbers")).associate{it.getInt("n") to it.getInt("zone")}
    private fun resultDraw(f:JSONObject,r:JSONObject){val balls=ints(r.getJSONArray("balls"));val zones=reportZones(f);label("Extragere oficială · categorii din analiza salvată",14,fg,true);drawTiles(balls,zones);zoneSummary(zoneCounts(balls,zones),"Extrase (6)");val sz=szActual(r);val z=sz?.let{szZoneMap(f.optJSONObject("sz"))[it]}?:-1;label("Superzahl extrasă: ${sz?:"—"} · ${zoneLetter(z)}",15,zoneColor(z),true)}
    private fun selectionSummary(f:JSONObject){val zones=reportZones(f);val selected=tickets(f.getJSONArray("tickets")).flatten();zoneSummary(zoneCounts(selected,zones),"Selectate (${selected.size})");val r=f.optJSONObject("result")?:return;val hit=ints(r.getJSONArray("balls"));val exact=selected.filter{it in hit};zoneSummary(zoneCounts(exact,zones),"Potriviri (${exact.size})");val distinct=exact.distinct();zoneSummary(zoneCounts(distinct,zones),"Distincte (${distinct.size})")}
    private fun szReportSummary(f:JSONObject){
        val p=f.optJSONObject("sz");val r=f.optJSONObject("result")
        if(p==null){label(if(r==null)"SZ încă nesalvată. Apasă din nou generarea pentru aceeași rundă, cu baza originală de 50 și toate cifrele SZ cunoscute." else "Raport anterior modulului SZ · fără predicții SZ retroactive.",12,muted);return}
        val picks=szChoices(p);label("${p.getString("version")} · ${picks.distinct().size} cifre distincte · max. ${p.getInt("cap")} repetări · salvat ${p.getString("created")}",12,muted)
        if(!isSzProspective(f))label("SZ retrospectivă · exclusă din statisticile prospective SZ",12,warm,true)
        val zones=szZoneMap(p);zoneSummary(zoneCounts(picks,zones),"SZ selectate (${picks.size})")
        val freq=(0..9).mapNotNull{d->val n=picks.count{it==d};if(n>0)"$d×$n" else null}.joinToString(" · ");label("Distribuție SZ: $freq",13,fg)
        label("Asocieri: ${p.getInt("shapeSamples")} runde cu ferestre complete · ${p.getInt("dayN")} în aceeași zi a săptămânii. Bonusurile sunt exploratorii.",12,muted)
        if(r!=null&&r.has("szHist")){val h=ints(r.getJSONArray("szHist"));val ctrl=ints(r.getJSONArray("szControlHist"));label("SZ exact: ${h.sum()}/${picks.size} · control ${ctrl.sum()}/${picks.size}\n2+SZ: ${h[2]} · 3+SZ: ${h[3]} · 4+SZ: ${h[4]} · 5+SZ: ${h[5]} · 6+SZ: ${h[6]}",14,positive,true)}
        else if(r!=null)label("Rezultatul SZ lipsește încă; nicio potrivire SZ evaluată.",12,warm)
    }
    private fun ticketRows(f:JSONObject){
        val res=f.optJSONObject("result");val hits=res?.let{ints(it.getJSONArray("balls"))}?:emptyList()
        val szPlan=f.optJSONObject("sz");val szPicks=szPlan?.let(::szChoices)?:emptyList();val szZones=szZoneMap(szPlan);val actualSz=szActual(res)
        // Always use the model's archived analysis, never the updated active CSV.
        val zones=objects(f.getJSONArray("numbers")).associate{it.getInt("n") to it.getInt("zone")}
        val bounds=PerformanceStats.scoreBounds(objects(f.getJSONArray("numbers")).map{it.optDouble("score",Double.NaN)})
        for((i,t) in objects(f.getJSONArray("tickets")).withIndex()){
            val balls=ints(t.getJSONArray("balls"));val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setBackgroundColor(panel);setPadding(dp(1),dp(8),dp(1),dp(8))}
            line.addView(TextView(this).apply{text="${i+1}.";setTextColor(muted);textSize=10f})
            for(n in balls){
                val z=zones[n]?:-1;val color=zoneColor(z);val exact=isExactMatch(n,hits)
                val tile=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(dp(1),0,dp(1),0)}
                tile.addView(TextView(this).apply{text="%02d".format(n);textSize=12f;gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD);setTextColor(if(exact)Color.rgb(12,46,26) else if(res!=null)muted else color);setPadding(0,dp(6),0,dp(6));background=android.graphics.drawable.GradientDrawable().apply{cornerRadius=dp(10).toFloat();setColor(if(exact)positive else Color.rgb(45,58,68));setStroke(dp(1),color)}},LinearLayout.LayoutParams(-1,-2))
                tile.addView(TextView(this).apply{text=when(z){0->"F";1->"C";2->"R";else->"?"};textSize=10f;gravity=Gravity.CENTER;setTextColor(color);setTypeface(null,Typeface.BOLD)},LinearLayout.LayoutParams(-1,-2))
                line.addView(tile,LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(1),0,dp(1),0)})
            }
            if(i<szPicks.size){val d=szPicks[i];val z=szZones[d]?:-1;val color=zoneColor(z);val exact=actualSz!=null&&d==actualSz
                val tile=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(dp(1),0,dp(1),0)}
                tile.addView(TextView(this).apply{text="SZ $d";textSize=11f;gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD);setTextColor(if(exact)Color.rgb(12,46,26) else if(actualSz!=null)muted else color);setPadding(0,dp(7),0,dp(7));background=android.graphics.drawable.GradientDrawable().apply{cornerRadius=dp(10).toFloat();setColor(if(exact)positive else Color.rgb(45,58,68));setStroke(dp(2),color)}},LinearLayout.LayoutParams(-1,-2))
                tile.addView(TextView(this).apply{text=zoneLetter(z);textSize=10f;gravity=Gravity.CENTER;setTextColor(color);setTypeface(null,Typeface.BOLD)},LinearLayout.LayoutParams(-1,-2));line.addView(tile,LinearLayout.LayoutParams(0,-2,1.3f).apply{setMargins(dp(1),0,dp(1),0)})
            }
            val score=PerformanceStats.index(t.optDouble("score",Double.NaN),bounds)
            val scoreTile=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(dp(1),0,dp(1),0)}
            scoreTile.addView(TextView(this).apply{text=score?.let{"$it%"}?:"—";textSize=12f;gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD);setTextColor(fg);setPadding(0,dp(6),0,dp(6))})
            scoreTile.addView(TextView(this).apply{text="Scor";textSize=9f;gravity=Gravity.CENTER;setTextColor(muted)})
            line.addView(scoreTile,LinearLayout.LayoutParams(0,-2,1.35f))
            if(res!=null){val n=balls.count{it in hits};line.addView(TextView(this).apply{text="$n/6";setTextColor(if(n>=3||(n==2&&actualSz!=null&&szPicks.getOrNull(i)==actualSz))positive else muted);textSize=10f;gravity=Gravity.CENTER},LinearLayout.LayoutParams(0,-2,.85f))}
            root.addView(line,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(5)})
        }
    }
    private fun activeForecasts(summary:String?=null){
        screen("Pronosticuri active","active");summary?.let{label(it,13,positive,true)};val all=store.forecasts();val latest=all.maxOfOrNull{it.getString("target")};if(latest==null){label("Nu există combinații salvate. Generează pentru modelul activ sau toate cele 4 modele.");return}
        val shown=all.filter{it.getString("target")==latest}.sortedBy{it.getString("variant")};label("Runda $latest · ${shown.size} configurații",18,positive,true);zoneLegend()
        button("Actualizează și verifică rezultatul"){task("Actualizare online",{cloudAfter{store.online()}}){r->activeForecasts();message(r.message)}}
        for(f in shown){val c=config(f.getJSONObject("config"));val r=f.optJSONObject("result");label(modelLabel(c),16,positive,true);label("Creat: ${f.getString("created")}",12,muted);if(!isProspective(f))label("Retrospectiv · exclus din statisticile prospective",13,warm,true);if(r==null)label("În așteptarea rezultatului",14,hot) else {resultDraw(f,r);label(ints(r.getJSONArray("hist")).mapIndexed{i,n->"$i = $n"}.joinToString(" · ")+" (numere potrivite = combinații)",13)};selectionSummary(f);szReportSummary(f);reportPerformance(f);ticketRows(f);button("Raport detaliat · ${c.model}"){detail(f)}}
    }
    private fun detail(f:JSONObject,summary:String?=null){detailId=f.getString("id");screen("Pronostic virtual · ${f.getString("target")}","detail");summary?.let{label(it,13,positive,true)};val c=config(f.getJSONObject("config"));val res=f.optJSONObject("result");label(modelLabel(c),15,positive,true);label("Creat: ${f.getString("created")}\nBază: ${f.getString("baseFirst")} – ${f.getString("baseLast")} · seed ${f.getLong("seed")}",13,muted);if(!isProspective(f))label("Retrospectiv · exclus din statisticile prospective",13,warm,true);zoneLegend();if(res!=null){resultDraw(f,res);label("Potriviri (exact): ${ints(res.getJSONArray("hist")).mapIndexed{i,n->"$i: $n"}.joinToString("   ")}",15);label("Control aleatoriu: ${ints(res.getJSONArray("controlHist")).mapIndexed{i,n->"$i: $n"}.joinToString("   ")}",13,muted)}else label("În așteptare. Pronosticul este salvat, nu se regenerează pentru aceeași configurație și dată.",14,muted)
        selectionSummary(f);szReportSummary(f);reportPerformance(f);ticketRows(f);if(res==null||(f.has("sz")&&szActual(res)==null))button("Actualizează și verifică rezultatul"){task("Actualizare online",{cloudAfter{store.online()}}){r->store.forecasts().firstOrNull{it.getString("id")==f.getString("id")}?.let{detail(it)}?:activeForecasts();message(r.message)}};button("Analiza celor 49 la data generării"){screen("Analiză salvată · ${f.getString("target")}","snapshot");label(modelLabel(c),14,muted);numberTable(objects(f.getJSONArray("numbers")).map(::numberInfo),c.windows)};button("Export raport JSON"){save("NP-${f.getString("target")}-${c.model}.json","application/json",f.toString(2))}}
    private fun statistics(){screen("Statistici prospective","stats");val reports=store.forecasts();val groups=reports.filter{it.has("result")&&isProspective(it)}.groupBy{it.getString("variant")};label("Numai pronosticuri salvate înainte de extragere. Variantele personalizate sunt separate de standard.",13,muted);val retrospective=reports.count{it.has("result")&&!isProspective(it)};if(retrospective>0)label("$retrospective rapoarte retrospective sunt disponibile în Rapoarte datate, nu în aceste statistici.",13,warm);if(groups.isEmpty())label("Nicio extragere prospectivă verificată încă.");for((name,fs)in groups.toSortedMap()){val h=IntArray(7);val b=IntArray(7);var covered=0;var bc=0;for(f in fs){val r=f.getJSONObject("result");val a=ints(r.getJSONArray("hist"));val c=ints(r.getJSONArray("controlHist"));for(i in 0..6){h[i]+=a[i];b[i]+=c[i]};if(a.drop(3).sum()>0)covered++;if(c.drop(3).sum()>0)bc++};val n=h.sum();label(name,18,positive,true);label("${fs.size} runde · $n combinații\nExact: ${h.mapIndexed{i,v->"$i=$v"}.joinToString(" · ")}\nControl: ${b.mapIndexed{i,v->"$i=$v"}.joinToString(" · ")}\nRunde cu ≥3: $covered/${fs.size} (control $bc)\n≥3 / 1000: %.2f (control %.2f)\nReper teoretic ≈ 18.64 / 1000".format(Locale.US,1000.0*h.drop(3).sum()/n,1000.0*b.drop(3).sum()/n),14);val drawn=IntArray(3);val picked=IntArray(3);val matched=IntArray(3);for(f in fs){val zones=reportZones(f);val balls=ints(f.getJSONObject("result").getJSONArray("balls"));val selected=tickets(f.getJSONArray("tickets")).flatten();val dz=zoneCounts(balls,zones);val pz=zoneCounts(selected,zones);val mz=zoneCounts(selected.filter{it in balls},zones);for(z in 0..2){drawn[z]+=dz[z];picked[z]+=pz[z];matched[z]+=mz[z]}};zoneSummary(drawn.toList(),"Extrase (${drawn.sum()})");zoneSummary(picked.toList(),"Selectate (${picked.sum()})");zoneSummary(matched.toList(),"Potriviri (${matched.sum()})");label("Selectate și potriviri: apariții în combinații, inclusiv repetări.",12,muted)};label("Acoperirea depinde de suprapunere. Datele nu sunt suficiente pentru o concluzie predictivă fără validare independentă.",12,muted);szStatistics(reports);button("Performanță · bare și procente"){performancePage()}}
    // Derived exclusively from archived selections and official observed results.
    private fun performance(f:JSONObject,prospectiveOnly:Boolean=false,control:Boolean=false):PerformanceStats.Tally?{
        val r=f.optJSONObject("result")?:return null
        if(prospectiveOnly&&!isProspective(f))return null
        val balls=ints(r.getJSONArray("balls"));val ts=tickets(f.getJSONArray("tickets"));val p=f.optJSONObject("sz")
        val actual=szActual(r);val eligible=p!=null&&actual!=null&&(!prospectiveOnly||isSzProspective(f))
        if(control&&!eligible)return null
        val picks=if(eligible&&p!=null){if(control)ints(p.getJSONArray("control"))else szChoices(p)}else emptyList()
        val matches=ts.indices.map{i->if(eligible&&i<picks.size)picks[i]==actual else null}
        return PerformanceStats.tally(ts.map{t->t.count{it in balls}},matches)
    }
    private fun performanceColor(i:Int)=when(i){0->warm;1->positive;2->cold;3->Color.rgb(190,148,242);4->hot;5->Color.rgb(244,111,125);else->muted}
    private fun percent(n:Int,total:Int)=if(total==0)"—" else "%.1f%%".format(Locale.US,100.0*n/total)
    private fun performanceBars(t:PerformanceStats.Tally){
        if(t.total==0){label("Nicio combinație verificată.",13,muted);return}
        label("Reușite observate: ${t.successes}/${t.total} · ${percent(t.successes,t.total)}",17,positive,true)
        for(i in PerformanceStats.categories.indices){
            val n=t.counts[i];if(i>=6&&n==0)continue
            val color=performanceColor(i)
            label("${PerformanceStats.categories[i]} · $n/${t.total} · ${percent(n,t.total)}",13,color,true)
            val bar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=t.total;progress=n;progressTintList=ColorStateList.valueOf(color);progressBackgroundTintList=ColorStateList.valueOf(panel)}
            root.addView(bar,LinearLayout.LayoutParams(-1,dp(8)).apply{bottomMargin=dp(5)})
        }
        if(t.unknownTwo>0)label("${t.unknownTwo} combinații cu exact 2 și SZ necunoscută/neeligibilă; nu sunt numărate ca reușite. Rata afișată este minimul confirmat.",12,warm)
    }
    private fun reportPerformance(f:JSONObject){
        val t=performance(f)?:return
        label("Performanța rundei",17,fg,true);performanceBars(t)
        if(!isProspective(f)||!isSzProspective(f)&&f.has("sz"))label("Raport retrospectiv integral sau SZ retrospectivă; exclusă componenta neeligibilă din statisticile prospective.",12,warm)
    }
    private fun performancePage(){
        screen("Performanță · rezultate observate","performance")
        label("Reușită = exact 2 + SZ sau minimum 3 numere. Categorii exclusive; 0/1 și 2 fără SZ nu intră la reușite. Procente din toate combinațiile verificate, nu șanse pentru runda viitoare.",13,muted)
        val reports=store.forecasts().filter{it.has("result")&&isProspective(it)}
        if(reports.isEmpty()){label("Nicio rundă prospectivă verificată.",14,muted);return}
        val standard=reports.filter{f->val c=config(f.getJSONObject("config"));c in Config.presets}
        fun section(name:String,fs:List<JSONObject>){
            label(name,19,positive,true);label("${fs.map{it.getString("target")}.distinct().size} runde distincte · ${fs.size} rapoarte",12,muted)
            val tallies=fs.mapNotNull{performance(it,true)};performanceBars(tallies.fold(PerformanceStats.empty){a,b->a.plus(b)})
            val paired=fs.filter{performance(it,true,true)!=null};if(paired.isNotEmpty()){
                val model=paired.mapNotNull{performance(it,true)}.fold(PerformanceStats.empty){a,b->a.plus(b)}
                val ctrl=paired.mapNotNull{performance(it,true,true)}.fold(PerformanceStats.empty){a,b->a.plus(b)}
                label("Comparație SZ pe aceleași 6 numere · ${ctrl.total} combinații cu SZ verificabilă prospectiv: model ${percent(model.successes,model.total)} · control ${percent(ctrl.successes,ctrl.total)}",13,muted)
            }
        }
        section("Global · cele 4 modele standard",standard)
        for(c in Config.presets){section("${c.model} · ${c.windows.joinToString("+")}",standard.filter{config(it.getJSONObject("config"))==c})}
        val custom=reports.filter{it !in standard}.groupBy{it.getString("variant")}
        for((name,fs) in custom.toSortedMap())section(name,fs)
        label("Modelele pot repeta combinații între ele; globalul numără fiecare selecție, nu probe independente. Controlul SZ compară doar distribuția SZ, nu un model complet aleatoriu. Variațiile personalizate sunt separate. Rapoartele retrospective rămân la Rapoarte datate.",12,muted)
        button("Statistici comparative existente"){statistics()}
    }
    private fun szStatistics(reports:List<JSONObject>){
        label("Superzahl · statistici independente",21,positive,true)
        val groups=reports.filter{isSzProspective(it)&&it.optJSONObject("result")?.has("szHist")==true}.groupBy{f->val p=f.getJSONObject("sz");"${f.getString("variant")} · ${p.getString("version")} · max. ${p.getInt("cap")}"}
        if(groups.isEmpty())label("Nicio rundă prospectivă SZ verificată încă.",14,muted)
        for((name,fs) in groups.toSortedMap()){val h=IntArray(7);val b=IntArray(7);var n=0;var covered=0;var ctrlCovered=0
            for(f in fs){val r=f.getJSONObject("result");val a=ints(r.getJSONArray("szHist"));val c=ints(r.getJSONArray("szControlHist"));n+=f.getJSONArray("tickets").length();for(i in 0..6){h[i]+=a[i];b[i]+=c[i]};if(a.drop(2).sum()>0)covered++;if(c.drop(2).sum()>0)ctrlCovered++}
            label(name,16,positive,true);label("${fs.size} runde · $n combinații\nSZ exact: ${h.sum()}/$n · %.2f%% (control %.2f%%)".format(Locale.US,100.0*h.sum()/n,100.0*b.sum()/n),14,fg)
            label((2..6).joinToString(" · "){"$it+SZ: ${h[it]} (control ${b[it]})"},13,fg);label("Runde cu ≥2+SZ: $covered/${fs.size} (control $ctrlCovered). Reper individual: 10%.",12,muted)
        };label("Controlul SZ folosește aceleași șase numere și aceeași limită de repetare. Rezultatele modelelor sunt corelate.",12,muted)
    }
    private fun settings(){screen("Setări algoritm","settings");val c=store.getConfig(store.activeModel());label(modelLabel(c),15,positive,true);button("Selectează modelul"){modelPicker("Model activ"){store.setActive(it);settings()}};val wins=field("Ferestre (5–50; max. 3, separate cu virgulă)",c.windows.joinToString(","));val n=field("Număr pronosticuri virtuale (1–100)",c.count.toString());val p=field("Candidați (max. 50.000)",c.candidates.toString());val ov=field("Suprapunere maximă (0–5)",c.overlap.toString());label("Multiplicatori ai formulei NP-RANK-05 (0–5; 1 = original)",14,muted);val weights=listOf("Mișcare imediată","Traiectorie 5 runde","Consens ferestre","Persistență fierbinte (+0,06)","Stabilitate zonă","Ascensiune rece").mapIndexed{i,s->field(s,c.weights[i].toString())};button("Salvează configurația experimentală"){val a=Config(c.model,wins.text.toString().split(Regex("[,; +]+")).map{it.trim().toInt()},n.text.toString().toInt(),p.text.toString().toInt(),ov.text.toString().toInt(),weights.map{it.text.toString().replace(',','.').toDouble()});store.setConfig(a);settings()};button("Restabilește presetul original ${c.model}"){store.setConfig(Config.presets.first{it.model==c.model});settings()};button("Restabilește toate cele patru preseturi"){Config.presets.forEach(store::setConfig);settings()};label("Superzahl · setare independentă",17,positive,true);val cap=field("Max. repetări SZ cerute per model (1–100)",store.szCap().toString());button("Salvează limita SZ"){store.setSzCap(cap.text.toString().trim().toInt());settings()};label("Implicit 3 pentru 10 combinații. Limita efectivă este ajustată doar dacă este necesar pentru numărul de combinații și minimum două cifre distincte (când sunt cel puțin două combinații). Nu schimbă rapoartele deja salvate.",12,muted);label("Actualizare manuală: numai când apeși butonul Actualizare. Nicio sincronizare automată la pornire sau generare.",14,muted);label("Modificările generează o variantă distinctă. Istoricul standard rămâne intact. Baza este fixă la 50, fără setare de extindere.",12,muted)}
    private fun backup(){screen("Backup / Restore / Export","backup");button("Cloud Backup · GitHub privat"){cloudHome()};button("Export backup JSON"){task("Pregătire backup",{store.export()}){r->backup();save("NeuroProbability-V7-backup.json","application/json",r)}};button("Restore backup JSON"){pick(103)};button("Export CSV LOTTO"){save("NeuroProbability-active50.csv","text/csv",DrawArchive.csv(store.archive()))};button("Export CSV EuroJackpot"){save("EuroJackpot-active50.csv","text/csv",EuroCore.csv(store.euro.archive()))};button("Export CSV KENO (tip activ)"){save("KENO-${store.keno.kind()}-active50.csv","text/csv",KenoCore.csv(store.keno.archive()))};label("Backup-ul V7 include Lotto 6aus49, EuroJackpot și KENO cu istoricul Observer separat. Backup-urile V6 rămân compatibile. Fiecare bază activă păstrează 50 de extrageri; toate cele 9 tipuri KENO sunt incluse în backup.",13,muted)}
    private fun pick(code:Int){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*"},code)}
    private fun save(name:String,mime:String,text:String){pendingExport=text.toByteArray(Charsets.UTF_8);startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type=mime;putExtra(Intent.EXTRA_TITLE,name)},102)}
    @Deprecated("Legacy document picker") override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){super.onActivityResult(requestCode,resultCode,data);if(resultCode!=RESULT_OK)return;val uri=data?.data?:return;try{if(requestCode==102){val b=pendingExport?:error("Export indisponibil; reîncearcă");contentResolver.openOutputStream(uri,"w")?.use{it.write(b)}?:error("Fișier indisponibil");pendingExport=null;message("Export salvat");return};val text=contentResolver.openInputStream(uri)?.bufferedReader()?.use{it.readText()}?:error("Fișier indisponibil");if(requestCode==101){val rows=DrawArchive.parse(text.lineSequence());require(rows.isNotEmpty());task("LOTTO · import CSV",{cloudAfter{store.merge(rows)}}){r->lottoHome();message(r.message)}}else if(requestCode==104){task("Import EuroJackpot",{cloudAfter{store.euro.merge(EuroCore.parse(text))}}){r->euroActive();message(r)}}else if(requestCode==105){task("Import KENO",{cloudAfter{store.keno.merge(KenoCore.parse(text))}}){r->kenoActive();message(r)}}else if(requestCode==103){AlertDialog.Builder(this).setMessage("Combină backup-ul cu datele existente?").setNegativeButton("Anulează",null).setPositiveButton("Restore"){_,_->task("Restaurare backup",{store.restore(text)}){r->SyncJob.schedule(this,false);home();message(r.message)}}.show()}}catch(e:Exception){message(e.message?:"Eroare fișier")}}
    @Deprecated("Legacy back navigation") override fun onBackPressed(){if(busy)return;when(page){"home"->super.onBackPressed();"lottoHome","euroHome","kenoHome","backup","cloud"->home();else->returnToSection()}}
    private fun observer(offset:Int=0){
        screen("Observer · baza de evaluare","observer");val p=store.observerPage(offset)
        label("Protocol fix OBS-01 · 50 extrageri anterioare · 4 modele × 13 configurații. Evaluare retrospectivă, fără schimbarea setărilor.",13,muted)
        label("${p.total} runde înregistrate · ${p.complete} complete · SQLite local",16,positive,true)
        button("Analiză cumulativă · toate ferestrele"){task("Analiză cumulativă",{store.observerAggregate()}){observerCumulative(it)}}
        button("Test Observer · izolat, rezultat fictiv"){task("Test Observer · fără salvare",{store.observerTest()}){r->screen("Rezultat test Observer","observerTest");label(r,14,positive);button("Înapoi la Observer"){observer()}}}
        button("Test stocare SQLite · fără modificări"){task("Test stocare izolată",{store.observerStorageTest()}){r->screen("Rezultat test SQLite","observerTest");label(r,14,positive);button("Înapoi la Observer"){observer()}}}
        if(p.rows.isEmpty())label("Nicio rundă evaluată. La următoarea actualizare validă se va crea automat o înregistrare datată.",14,muted)
        else label("Runde ${p.offset+1}–${p.offset+p.rows.size} din ${p.total}",13,muted)
        if(p.offset>0)button("‹ Runde mai recente"){observer(p.offset-ObserverDatabase.PAGE_SIZE)}
        for(r in p.rows)button("${r.round} · ${if(r.complete)"52 evaluări" else "incomplet"}"){observerRound(store.observerRound(r.round))}
        if(p.offset+p.rows.size<p.total)button("Runde mai vechi ›"){observer(p.offset+ObserverDatabase.PAGE_SIZE)}
    }
    private fun observerRound(r:JSONObject){
        screen("Observer · ${r.getString("round")}","observerRound");button("Înapoi la baza Observer"){observer()}
        label("Rezultat observat: ${r.getString("actual")}",17,positive,true)
        label("Bază anterioară: ${r.getString("baseFirst")} – ${r.getString("baseLast")} · 50/50\n${r.getString("mode")} · salvat ${r.getString("recorded")}",13,muted)
        if(r.has("error")){label("Evaluare indisponibilă: ${r.getString("error")}",14,hot);return}
        for(m in ObserverLedger.models(r)){val w=ints(m.getJSONArray("windows")).joinToString("+");label("${m.getString("model")} [$w] · rezultat ${m.getString("structure")}",15,positive,true);button("Dovezi · $w"){observerModel(r,m)}}
        for(f in store.forecasts().filter{it.getString("target")==r.getString("round")})button("Raport original salvat · ${f.getString("variant")}"){detail(f)}
        label("Configurațiile Observer sunt standardizate (10 selecții, 2500 candidați, max. 3 comune). Rapoartele originale, inclusiv setările personalizate, rămân separate.",12,muted)
    }
    private fun observerModel(r:JSONObject,m:JSONObject){
        val windows=ints(m.getJSONArray("windows")).joinToString("+");screen("Observer · ${m.getString("model")} [$windows]","observerModel");button("Înapoi la rundă"){observerRound(r)}
        label("Runda ${r.getString("round")} · ${m.getString("structure")}",16,positive,true)
        label("Caracteristici înainte de rezultat (analiza bazei anterioare)",13,muted)
        for(s in ObserverLedger.texts(m.getJSONArray("observed")))label(s,13,when{ "(F)" in s->hot;"(C)" in s->warm;"(R)" in s->cold;else->fg})
        button("Toate numerele · analiza de referință"){screen("Analiză anterioară · $windows","observerAnalysis");button("Înapoi la model"){observerModel(r,m)};for(s in ObserverLedger.texts(m.getJSONArray("analysis")))label(s,13,when{"(F)" in s->hot;"(C)" in s->warm;"(R)" in s->cold;else->fg})}
        label("Toate cele 13 configurații (inclusiv zero potriviri eligibile)",14,muted,true)
        for(t in ObserverLedger.trials(m)){val h=ints(t.getJSONArray("hits"));val c=ints(t.getJSONArray("control"));button("${ObserverDesign.description(t.getString("id"))} · ${if(t.getBoolean("complete"))"${h.sum()}/10 · control ${c.sum()}/10" else "incomplet"}"){observerTrial(r,m,t)}}
    }
    private fun observerTrial(r:JSONObject,m:JSONObject,t:JSONObject){
        screen("Observer · configurație","observerTrial");button("Înapoi la model"){observerModel(r,m)}
        label("${r.getString("round")} · ${m.getString("model")} · ${ObserverDesign.description(t.getString("id"))}",16,positive,true)
        val w=t.getJSONArray("weights");for(i in ObserverDesign.terms.indices)label("${ObserverDesign.terms[i]} = ${w.getDouble(i)}",13,muted)
        if(!t.getBoolean("complete")){label("Configurație incompletă · nu intră în comparația cumulativă",14,hot);return}
        val h=ints(t.getJSONArray("hits"));val c=ints(t.getJSONArray("control"));val cats=ObserverLedger.texts(r.getJSONArray("categories"));label("Reușite observate ${h.sum()}/10 · control ${c.sum()}/10",16,positive,true)
        for(i in cats.indices)label("${cats[i]}: ${h[i]} · control ${c[i]}",13,if(h[i]>0)positive else muted)
        label("Selecții retrospective · * = potrivire exactă · F/C/R la baza anterioară",13,muted)
        for(s in ObserverLedger.texts(t.getJSONArray("evidence")))label(s,13,fg)
    }
    private fun observerCumulative(a:ObserverAggregate){
        screen("Observer · comparație cumulativă","observerCumulative");button("Înapoi la Observer"){observer()}
        val n=a.complete*10L
        label("${a.complete} runde comune tuturor celor 52 de teste · $n selecții per configurație. ${a.total-a.complete} runde incomplete excluse.",14,muted)
        label("Rezultatele sunt retrospective; comparația nu dovedește un avantaj pentru extragerile viitoare.",13,hot)
        if(n==0L){label("Date insuficiente.");return}
        label("Referința · aceleași runde, toate ferestrele",15,positive,true)
        for(p in Config.presets){val t=a.trials.getValue(p.model to "REF");label("${p.model} [${p.windows.joinToString("+")}] · ${t.hits.sum()}/$n · control ${t.control.sum()}/$n",14,positive);button("Configurații cumulative · ${p.model}"){observerCumulativeModel(a,p.model)}}
    }
    private fun observerCumulativeModel(a:ObserverAggregate,model:String){
        screen("Observer · $model","observerCumulativeModel");button("Înapoi la comparație"){observerCumulative(a)}
        val n=a.complete*10L;val cats=a.categories
        label("Structuri F/C/R ale rezultatelor observate (numere principale)",14,muted,true)
        for((shape,count) in a.shapes.getValue(model).toSortedMap())label("$shape · $count/${a.complete} runde",13,fg)
        for((id,_)in ObserverDesign.variants()){val t=a.trials.getValue(model to id);label(ObserverDesign.description(id),15,positive,true);label("${t.hits.sum()}/$n · control ${t.control.sum()}/$n · runde cu potriviri eligibile ${t.favorable}/${a.complete}",13,fg);label(cats.indices.joinToString(" · "){"${cats[it]}=${t.hits[it]} (control ${t.control[it]})"},12,muted)}
    }
}

// Presentation only. Semantic colors are shared across games; game identity is separate.
internal object UiPalette {
    data class Style(val key:String,val icon:String,val fill:Int,val game:Boolean=false)
    private fun rgb(hex:Int)=hex or 0xff000000.toInt()
    private fun style(key:String,icon:String,hex:Int,game:Boolean=false)=Style(key,icon,rgb(hex),game)
    val lotto=style("lotto","●",0x704050,true)
    val euro=style("euro","◆",0x51417D,true)
    val keno=style("keno","▦",0x245E55,true)
    val navigation=style("navigation","‹",0x35434F)
    val generation=style("generation","▶",0x285786)
    val active=style("active","▸",0x354D70)
    val analysis=style("analysis","≋",0x275666)
    val result=style("result","▤",0x3C4B74)
    val stats=style("stats","▥",0x5C477B)
    val observer=style("observer","◎",0x72511E)
    val finance=style("finance","€",0x285D41)
    val sync=style("sync","↻",0x1D5C6B)
    val data=style("data","▦",0x405367)
    val import=style("import","↑",0x3E5969)
    val export=style("export","↓",0x43556A)
    val settings=style("settings","⚙",0x53495F)
    val safety=style("safety","◇",0x48515E)
    val check=style("check","✓",0x3D5A49)
    val destructive=style("destructive","!",0x813E45)
    val neutral=style("neutral","›",0x3A4858)
    val all=listOf(lotto,euro,keno,navigation,generation,active,analysis,result,stats,observer,finance,sync,data,import,export,settings,safety,check,destructive,neutral)
    private fun normalize(s:String)=java.text.Normalizer.normalize(s.lowercase(java.util.Locale.ROOT),java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"),"")
    fun accent(section:String)=rgb(when(section){"lotto"->0xF2A5B6;"euro"->0xC8B6FA;"keno"->0x91DECB;else->0xE8EFF4})
    fun button(text:String,section:String,page:String):Style {
        val s=normalize(text).trim()
        fun starts(vararg a:String)=a.any{s.startsWith(it)}
        fun has(vararg a:String)=a.any{s.contains(it)}
        if(page=="home") when(s){
            "lotto 6aus49 · 6/49 + sz"->return lotto
            "eurojackpot · 5/50 + 2/12"->return euro
            "keno · 20/70 · tipuri 2–10"->return keno
        }
        return when {
            starts("‹","inapoi","pagina precedenta","pagina urmatoare","mai vechi","runde mai vechi","mai recente") -> navigation
            starts("resetare","reseteaza","restabileste","sterge") -> destructive
            has("bilant","castig si pierdere","castig / pierdere","preluarea cotelor") -> finance
            starts("export") -> export
            starts("import","adauga extragere","adaugare manuala") -> import
            starts("backup","restore","restaurare backup") -> safety
            starts("test virtual","pronostic virtual nou","genereaza") -> generation
            starts("test motor","test stocare","test observer","test sincronizare","valideaza","verifica si salveaza") -> check
            starts("actualizare","actualizeaza","ultima actualizare") -> sync
            starts("pronosticuri active","pronosticuri salvate","toate cele 4 modele") -> active
            has("observer","52 configuratii") || starts("dovezi","configuratii cumulative") -> observer
            starts("performanta","statistici","analiza cumulativa","compara","categorii") -> stats
            starts("frecvente","superzahl","eurozahlen","analiza celor","toate numerele","toate cele 70") -> analysis
            starts("rezultate","raport") || has("rapoarte ref") -> result
            starts("baza csv") -> data
            starts("setari","alege","selecteaza","schimba","salveaza","model de referinta","keno ") -> settings
            Regex("^(np|ej|kn)-0[1-4]\\b").containsMatchIn(s) -> if(page.contains("settings",true)||page.contains("protocol",true))settings else analysis
            Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(s) -> if(page.contains("observer",true))observer else result
            page.contains("observer",true) -> observer
            page.contains("balance",true) -> finance
            page.contains("settings",true)||page.contains("protocol",true) -> settings
            else -> neutral
        }
    }
}
