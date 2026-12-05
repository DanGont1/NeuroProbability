package com.neuroprobability

import java.time.LocalDate
import java.time.DayOfWeek
import kotlin.math.abs
import kotlin.random.Random

internal data class EuroDraw(val date:LocalDate,val main:List<Int>,val extra:List<Int>){
    init { require(date>=LocalDate.of(2022,3,25)&&date.dayOfWeek in listOf(DayOfWeek.TUESDAY,DayOfWeek.FRIDAY)); require(main.size==5&&main==main.distinct().sorted()&&main.all{it in 1..50});require(extra.size==2&&extra==extra.distinct().sorted()&&extra.all{it in 1..12}) }
    fun row()="$date,${main.joinToString(",")},${extra.joinToString(",")}" 
}
internal data class EuroInfo(val n:Int,val rank:Double,val zone:Int,val freq:List<Int>,val f50:Int,val v:Double,val v5:Double,val terms:List<Double>){ fun score(w:List<Double>)=terms.indices.sumOf{terms[it]*w[it]} }
internal data class EuroPair(val main:List<Int>,val extra:List<Int>){fun text()="${main.joinToString(" ")} + ${extra.joinToString(" ")}"}
internal data class EuroTrial(val id:String,val weights:List<Double>,val hits:List<Int>,val control:List<Int>,val evidence:List<String>,val controls:List<String>)
internal data class EuroModel(val id:String,val windows:List<Int>,val main:List<EuroInfo>,val extra:List<EuroInfo>,val trials:List<EuroTrial>)
internal data class EuroPlannedTrial(val id:String,val weights:List<Double>,val chosen:List<EuroPair>,val control:List<EuroPair>)
internal data class EuroPlannedModel(val id:String,val windows:List<Int>,val main:List<EuroInfo>,val extra:List<EuroInfo>,val trials:List<EuroPlannedTrial>)
internal object EuroCore {
    const val VERSION="EJ-OBS-01"
    const val HEADER="date,n1,n2,n3,n4,n5,e1,e2"
    val windows=listOf(listOf(25),listOf(33),listOf(25,33),listOf(25,33,50))
    val variants=listOf("REF" to List(6){1.0})+(0..5).flatMap{i->listOf(0.5,1.5).map{w->"M${i+1}=$w" to List(6){j->if(i==j)w else 1.0}}}
    val categories=(0..5).flatMap{m->(0..2).map{e->"$m+$e"}}
    val eligible=setOf("5+2","5+1","5+0","4+2","4+1","3+2","4+0","2+2","3+1","3+0","1+2","2+1")
    fun next(d:LocalDate):LocalDate {var n=d.plusDays(1);while(n.dayOfWeek !in listOf(DayOfWeek.TUESDAY,DayOfWeek.FRIDAY))n=n.plusDays(1);return n}
    fun parse(s:String):List<EuroDraw>{
        val map=sortedMapOf<LocalDate,EuroDraw>();for(line in s.removePrefix("\uFEFF").lineSequence().map{it.trim()}.filter{it.isNotEmpty()&&it!=HEADER}){
            val p=line.split(',').map{it.trim()};require(p.size==8){"CSV EuroJackpot: sunt necesare data și 7 numere"};val d=EuroDraw(LocalDate.parse(p[0]),p.subList(1,6).map{it.toInt()}.sorted(),p.subList(6,8).map{it.toInt()}.sorted());require(map[d.date]==null||map[d.date]==d){"Conflict ${d.date}"};map[d.date]=d
        };return map.values.toList()
    }
    fun validBase(rows:List<EuroDraw>){require(rows.size==50&&rows.zipWithNext().all{(a,b)->next(a.date)==b.date}){"Baza EuroJackpot trebuie să conțină exact 50 de runde consecutive"}}
    fun csv(rows:List<EuroDraw>):String {validBase(rows);return HEADER+"\n"+rows.joinToString("\n",postfix="\n"){it.row()}}
    fun zone(z:Int)=listOf("F","C","R")[z]
    private fun ranks(v:DoubleArray):DoubleArray {val o=v.indices.sortedWith(compareByDescending<Int>{v[it]}.thenBy{it});val r=DoubleArray(v.size);var i=0;while(i<o.size){var j=i+1;while(j<o.size&&v[o[j]]==v[o[i]])j++;for(k in i until j)r[o[k]]=(i+1+j)/2.0;i=j};return r}
    fun analyze(rows:List<EuroDraw>,ws:List<Int>,extra:Boolean):List<EuroInfo>{
        validBase(rows);require(ws in windows);val n=if(extra)12 else 50
        fun counts(end:Int,w:Int):IntArray {val a=IntArray(n);for(i in maxOf(0,end-w) until end)for(v in if(extra)rows[i].extra else rows[i].main)a[v-1]++;return a}
        fun zones(r:DoubleArray):IntArray {val z=IntArray(n);r.indices.sortedWith(compareBy<Int>{r[it]}.thenBy{it}).forEachIndexed{i,j->z[j]=if(i<n/3)0 else if(i<n-n/3)1 else 2};return z}
        val hist=(40..50).map{end->val rs=ws.map{w->ranks(counts(end,w).map{it.toDouble()}.toDoubleArray())};ranks(DoubleArray(n){j->-rs.sumOf{it[j]}})}
        val zh=hist.map(::zones);val cur=hist.last();val z=zh.last();val fs=ws.map{counts(50,it)};val f50=counts(50,50);val wz=fs.map{zones(ranks(it.map{v->v.toDouble()}.toDoubleArray()))}
        return (0 until n).map{j->val v=(hist[9][j]-cur[j])*49/n;val v5=(hist[5][j]-cur[j])*49/n;var age=1;for(k in 9 downTo 0){if(zh[k][j]!=z[j])break;age++};val changes=(1..10).count{zh[it][j]!=zh[it-1][j]};val c=listOf(if(abs(v)<=.5).22 else if(abs(v)<=3).08 else -.12,if(abs(v5)<=.5).18 else if(v5>3&&v5<=8).12 else if(abs(v5)>8)-.10 else 0.0,if(wz.all{it[j]==0}).17 else if(wz.all{it[j]==2})-.08 else 0.0,if(age>=8&&z[j]==0).06 else 0.0,if(changes<=1).08 else 0.0,if(z[j]==2&&v>0&&v<=3).10 else 0.0);EuroInfo(j+1,cur[j],z[j],fs.map{it[j]},f50[j],v,v5,c)}
    }
    private fun sample(n:Int,k:Int,r:Random):List<Int>{val a=IntArray(n){it+1};for(i in 0 until k){val j=r.nextInt(i,n);val v=a[i];a[i]=a[j];a[j]=v};return a.take(k).sorted()}
    private fun pool(seed:Long):List<EuroPair>{val rng=Random(seed);val a=linkedSetOf<EuroPair>();while(a.size<2500)a.add(EuroPair(sample(50,5,rng),sample(12,2,rng)));return a.toList()}
    private fun select(pool:List<EuroPair>):List<EuroPair>{val out=mutableListOf<EuroPair>();for(x in pool){if(out.all{y->x.main.count{it in y.main}<=3})out.add(x);if(out.size==10)break};check(out.size==10);return out}
    fun category(p:EuroPair,d:EuroDraw)=p.main.count{it in d.main}*3+p.extra.count{it in d.extra}
    private fun tally(ps:List<EuroPair>,d:EuroDraw):List<Int>{val a=IntArray(18);for(p in ps)a[category(p,d)]++;return a.toList()}
    // No result is supplied at generation time. The existing deterministic protocol is unchanged.
    fun plan(base:List<EuroDraw>,target:LocalDate):List<EuroPlannedModel>{
        validBase(base);require(next(base.last().date)==target){"Lipsește o rundă înainte de $target"}
        val pool=pool(20261205L+target.toEpochDay()*811L);val control=select(pool)
        return windows.mapIndexed{i,ws->val main=analyze(base,ws,false);val extra=analyze(base,ws,true)
            val trials=variants.map{(id,w)->val a=main.map{it.score(w)};val b=extra.map{it.score(w)};val chosen=select(pool.sortedByDescending{p->(p.main.sumOf{a[it-1]}/5+p.extra.sumOf{b[it-1]}/2)/2});EuroPlannedTrial(id,w,chosen,control)};EuroPlannedModel("EJ-0${i+1}",ws,main,extra,trials)
        }
    }
    fun settle(plan:List<EuroPlannedModel>,d:EuroDraw):List<EuroModel> = plan.map{m->
        val trials=m.trials.map{t->val evidence:(EuroPair)->String={p->"${p.text()} · ${categories[category(p,d)]}"};EuroTrial(t.id,t.weights,tally(t.chosen,d),tally(t.control,d),t.chosen.map(evidence),t.control.map(evidence))}
        EuroModel(m.id,m.windows,m.main,m.extra,trials)
    }
    fun evaluate(base:List<EuroDraw>,d:EuroDraw):List<EuroModel> = settle(plan(base,d.date),d)
    // Exact dated row from the English yearly archive; reject missing or ambiguous rows.
    fun parseArchive(text:String,target:LocalDate):EuroDraw {
        val date=target.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu"))
        val pattern=Regex("""(?<![0-9])${Regex.escape(date)}\s+((?:[0-9]{1,2}\s+){4}[0-9]{1,2})\s*\+\s*([0-9]{1,2})\s+([0-9]{1,2})(?![0-9])""")
        val matches=pattern.findAll(text.replace('\u00a0',' ').replace('\u202f',' ')).map{m->
            val main=m.groupValues[1].trim().split(Regex("""\s+""")).map{it.toInt()}.sorted()
            EuroDraw(target,main,listOf(m.groupValues[2].toInt(),m.groupValues[3].toInt()).sorted())
        }.distinct().toList()
        require(matches.size==1){"Arhiva nu confirmă univoc extragerea $target"};return matches.single()
    }
    fun parseOfficial(text:String):EuroDraw {
        val m=Regex("Ergebnisse\\s+vom\\s+[^,]+,\\s*den\\s+(\\d{2})\\.(\\d{2})\\.(\\d{4})\\s+((?:\\d{1,2}\\s+){6}\\d{1,2})\\s+Gezogene\\s+Reihenfolge",RegexOption.IGNORE_CASE).find(text.replace(' ',' '))?:error("Formatul WestLotto nu a putut fi verificat")
        val (dd,mm,yyyy,nums)=m.destructured;val n=nums.split(Regex("\\s+")).map{it.toInt()};return EuroDraw(LocalDate.of(yyyy.toInt(),mm.toInt(),dd.toInt()),n.take(5).sorted(),n.drop(5).sorted())
    }
}
