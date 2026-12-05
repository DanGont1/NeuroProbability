package com.neuroprobability

import java.time.LocalDate
import kotlin.math.abs
import kotlin.random.Random

internal data class KenoDraw(val date:LocalDate,val balls:List<Int>){
    init{require(balls.size==20&&balls==balls.distinct().sorted()&&balls.all{it in 1..70}){"KENO: 20 numere distincte între 1 și 70"}}
    fun row()="$date,${balls.joinToString(",")}"
}
internal data class KenoInfo(val n:Int,val rank:Double,val zone:Int,val freq:List<Int>,val f50:Int,val v:Double,val v5:Double,val terms:List<Double>){fun score(w:List<Double>)=terms.indices.sumOf{terms[it]*w[it]}}
internal data class KenoTrial(val id:String,val weights:List<Double>,val chosen:List<List<Int>>,val control:List<List<Int>>)
internal data class KenoModel(val id:String,val windows:List<Int>,val info:List<KenoInfo>,val trials:List<KenoTrial>)
internal object KenoCore{
    const val VERSION="KEN-OBS-01"
    val HEADER="date,"+(1..20).joinToString(","){"n$it"}
    val windows=listOf(listOf(25),listOf(33),listOf(25,33),listOf(25,33,50))
    val variants=listOf("REF" to List(6){1.0})+(0..5).flatMap{i->listOf(0.5,1.5).map{w->"M${i+1}=$w" to List(6){j->if(i==j)w else 1.0}}}
    fun next(d:LocalDate)=d.plusDays(1)
    fun zone(z:Int)=listOf("F","C","R").getOrElse(z){"?"}
    fun eligible(k:Int,h:Int):Boolean{require(k in 2..10&&h in 0..k);return when(k){2->h==2;3,4->h>=2;5,6->h>=3;7->h>=4;8->h==0||h>=4;else->h==0||h>=5}}
    fun parse(s:String):List<KenoDraw>{val map=sortedMapOf<LocalDate,KenoDraw>();for(line in s.removePrefix("\uFEFF").lineSequence().map{it.trim()}.filter{it.isNotEmpty()&&it!=HEADER}){val a=line.split(',').map{it.trim()};require(a.size==21){"CSV KENO: data și 20 numere"};val d=KenoDraw(LocalDate.parse(a[0]),a.drop(1).map{it.toInt()}.sorted());require(map[d.date]==null||map[d.date]==d){"Conflict ${d.date}"};map[d.date]=d};return map.values.toList()}
    fun validBase(rows:List<KenoDraw>){require(rows.size==50&&rows.zipWithNext().all{(a,b)->next(a.date)==b.date}){"KENO: exact 50 de zile consecutive"}}
    fun csv(rows:List<KenoDraw>):String{validBase(rows);return HEADER+"\n"+rows.joinToString("\n",postfix="\n"){it.row()}}
    private fun ranks(v:DoubleArray):DoubleArray{val o=v.indices.sortedWith(compareByDescending<Int>{v[it]}.thenBy{it});val r=DoubleArray(v.size);var i=0;while(i<o.size){var j=i+1;while(j<o.size&&v[o[j]]==v[o[i]])j++;for(k in i until j)r[o[k]]=(i+1+j)/2.0;i=j};return r}
    fun analyze(rows:List<KenoDraw>,ws:List<Int>):List<KenoInfo>{
        validBase(rows);require(ws in windows);val n=70
        fun counts(end:Int,w:Int):IntArray{val a=IntArray(n);for(i in maxOf(0,end-w) until end)for(v in rows[i].balls)a[v-1]++;return a}
        fun zones(r:DoubleArray):IntArray{val z=IntArray(n);r.indices.sortedWith(compareBy<Int>{r[it]}.thenBy{it}).forEachIndexed{i,j->z[j]=if(i<n/3)0 else if(i<n-n/3)1 else 2};return z}
        val hist=(40..50).map{end->val rs=ws.map{w->ranks(counts(end,w).map{it.toDouble()}.toDoubleArray())};ranks(DoubleArray(n){j->-rs.sumOf{it[j]}})}
        val zh=hist.map(::zones);val cur=hist.last();val z=zh.last();val fs=ws.map{counts(50,it)};val f50=counts(50,50);val wz=fs.map{zones(ranks(it.map{v->v.toDouble()}.toDoubleArray()))}
        return (0 until n).map{j->val v=(hist[9][j]-cur[j])*49/n;val v5=(hist[5][j]-cur[j])*49/n;var age=1;for(k in 9 downTo 0){if(zh[k][j]!=z[j])break;age++};val changes=(1..10).count{zh[it][j]!=zh[it-1][j]};val c=listOf(if(abs(v)<=.5).22 else if(abs(v)<=3).08 else -.12,if(abs(v5)<=.5).18 else if(v5>3&&v5<=8).12 else if(abs(v5)>8)-.10 else 0.0,if(wz.all{it[j]==0}).17 else if(wz.all{it[j]==2})-.08 else 0.0,if(age>=8&&z[j]==0).06 else 0.0,if(changes<=1).08 else 0.0,if(z[j]==2&&v>0&&v<=3).10 else 0.0);KenoInfo(j+1,cur[j],z[j],fs.map{it[j]},f50[j],v,v5,c)}
    }
    private fun sample(k:Int,r:Random):List<Int>{val a=IntArray(70){it+1};for(i in 0 until k){val j=r.nextInt(i,70);val v=a[i];a[i]=a[j];a[j]=v};return a.take(k).sorted()}
    fun overlap(k:Int)=k*3/5
    private fun select(pool:List<List<Int>>,k:Int):List<List<Int>>{val out=mutableListOf<List<Int>>();for(x in pool){if(out.all{y->x.count{it in y}<=overlap(k)})out.add(x);if(out.size==10)break};check(out.size==10){"Selecții insuficiente pentru protocol"};return out}
    fun plan(base:List<KenoDraw>,target:LocalDate,k:Int):List<KenoModel>{
        validBase(base);require(target==next(base.last().date)&&k in 2..10);val rng=Random(20261205L+target.toEpochDay()*811L+k*97L);val p=linkedSetOf<List<Int>>();while(p.size<2000)p.add(sample(k,rng));val pool=p.toList();val control=select(pool,k)
        return windows.mapIndexed{i,w->val info=analyze(base,w);val trials=variants.map{(id,weights)->val scores=info.map{it.score(weights)};val chosen=select(pool.sortedByDescending{t->t.sumOf{scores[it-1]}/k},k);KenoTrial(id,weights,chosen,control)};KenoModel("KN-0${i+1}",w,info,trials)}
    }
    fun tally(tickets:List<List<Int>>,d:KenoDraw,k:Int):List<Int>{val a=IntArray(k+1);for(t in tickets){require(t.size==k&&t.distinct().size==k&&t.all{it in 1..70});a[t.count{it in d.balls}]++};return a.toList()}
    fun parseOfficial(text:String):KenoDraw{val m=Regex("Ergebnisse\\s+vom\\s+[^,]+,\\s*den\\s+(\\d{2})\\.(\\d{2})\\.(\\d{4})\\s+((?:\\d{1,2}\\s+){19}\\d{1,2})\\s+Gezogene\\s+Reihenfolge",RegexOption.IGNORE_CASE).find(text.replace('\u00a0',' '))?:error("Format WestLotto neconfirmat");val (d,mo,y,nums)=m.destructured;return KenoDraw(LocalDate.of(y.toInt(),mo.toInt(),d.toInt()),nums.trim().split(Regex("\\s+")).map{it.toInt()}.sorted())}
    fun parseArchive(text:String,target:LocalDate):KenoDraw{val months=listOf("Januar","Februar","März","April","Mai","Juni","Juli","August","September","Oktober","November","Dezember");val day="${target.dayOfMonth}. ${months[target.monthValue-1]}";val pattern=Regex("(?<![0-9])${Regex.escape(day)}\\s+((?:[0-9]{1,2}\\s+){19}[0-9]{1,2})(?![0-9])");val a=pattern.findAll(text.replace('\u00a0',' ').replace('\u202f',' ')).map{m->KenoDraw(target,m.groupValues[1].trim().split(Regex("\\s+")).map{it.toInt()}.sorted())}.distinct().toList();require(a.size==1){"Arhiva nu confirmă univoc $target"};return a.single()}
}
