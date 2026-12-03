package com.neuroprobability

import java.time.LocalDate
import java.time.DayOfWeek
import kotlin.math.abs

data class Draw(val date: LocalDate, val balls: List<Int>, val sz: Int? = null) {
    init { require(balls.size == 6 && balls.distinct().size == 6 && balls.all { it in 1..49 }); require(sz == null || sz in 0..9) }
}
object DrawArchive {
    const val LIMIT = 50
    const val HEADER = "date,ball_1,ball_2,ball_3,ball_4,ball_5,ball_6,superzahl"
    fun parse(lines: Sequence<String>): List<Draw> {
        val rows = sortedMapOf<LocalDate, Draw>()
        for (raw in lines) {
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isBlank() || line.startsWith("date,")) continue
            val p = line.split(',').map { it.trim() }
            require(p.size in 7..8) { "Rând CSV invalid" }
            val date = LocalDate.parse(p[0]); if (date < LocalDate.of(2023,1,18)) continue
            val d = Draw(date, p.subList(1,7).map { it.toInt() }.sorted(), p.getOrNull(7)?.takeIf { it.isNotBlank() }?.toInt())
            rows[date] = combine(rows[date],d)
            if (rows.size > LIMIT) rows.remove(rows.firstKey())
        }
        return rows.values.toList()
    }
    fun combine(a: Draw?, b: Draw): Draw {
        if (a == null) return b.copy(balls=b.balls.sorted())
        require(a.balls.sorted() == b.balls.sorted() && (a.sz == null || b.sz == null || a.sz == b.sz)) { "Conflict la data ${b.date}; verifică sursa." }
        return b.copy(balls=b.balls.sorted(),sz=b.sz ?: a.sz)
    }
    fun merge(old: List<Draw>, incoming: List<Draw>): List<Draw> {
        val m = sortedMapOf<LocalDate,Draw>()
        for (d in old + incoming) { m[d.date] = combine(m[d.date],d); if (m.size > LIMIT) m.remove(m.firstKey()) }
        return m.values.toList().also { require(it.size == LIMIT) { "Baza trebuie să aibă 50 de extrageri" } }
    }
    fun csv(rows: List<Draw>): String {
        require(rows.size == LIMIT && rows.map { it.date }.distinct().size == LIMIT)
        return HEADER + "\n" + rows.sortedBy { it.date }.joinToString("\n",postfix="\n") { "${it.date},${it.balls.sorted().joinToString(",")},${it.sz ?: ""}" }
    }
    fun next(date: LocalDate): LocalDate { var d=date.plusDays(1); while(d.dayOfWeek != DayOfWeek.WEDNESDAY && d.dayOfWeek != DayOfWeek.SATURDAY) d=d.plusDays(1); return d }
}
data class Config(val model: String, val windows: List<Int>, val count: Int=10, val candidates: Int=2500, val overlap: Int=3, val weights: List<Double> = List(6){1.0}) {
    init { require(windows.isNotEmpty() && windows.size<=3 && windows.distinct().size==windows.size && windows.all { it in 5..50 }); require(count in 1..100 && candidates in count..50000 && overlap in 0..5); require(weights.size==6 && weights.all { it.isFinite() && it in 0.0..5.0 }) }
    companion object {
        val presets = listOf(Config("NP-01",listOf(25)),Config("NP-02",listOf(33)),Config("NP-03",listOf(25,33)),Config("NP-04",listOf(25,33,50)))
    }
}
data class NumberInfo(val number:Int,val rank:Double,val zone:Int,val frequency:List<Int>,val frequency50:Int,val velocity:Double,val trajectory:Double,val score:Double)
data class Candidate(val balls:List<Int>,val score:Double,val rank:Int)
class Lcg(seed: Long) {
    private var state = seed and 0xffffffffL
    fun next():Double { state=(1664525L*state+1013904223L) and 0xffffffffL;return state/4294967296.0 }
    fun sample():List<Int> { val a=IntArray(49){it+1};for(i in 0..5){val j=i+(next()*(49-i)).toInt();val v=a[i];a[i]=a[j];a[j]=v};return a.take(6).sorted() }
}
// Progress events report completed operations only; no simulated work or delay.
data class GenerationStep(val stage:String,val done:Int,val total:Int)
object RankEngine {
    private fun zone(rank:Double)=if(rank<=16)0 else if(rank<=33)1 else 2
    private fun ranks(values:DoubleArray):DoubleArray {
        val order=values.indices.sortedWith(compareByDescending<Int>{values[it]}.thenBy{it});val result=DoubleArray(49);var i=0
        while(i<49){var j=i+1;while(j<49 && values[order[j]]==values[order[i]])j++;for(k in i until j)result[order[k]]=(i+1+j)/2.0;i=j};return result
    }
    private fun counts(rows:List<Draw>, end:Int,w:Int):IntArray {val a=IntArray(49);for(i in maxOf(0,end-w) until end)for(n in rows[i].balls)a[n-1]++;return a}
    fun analyze(input:List<Draw>, config:Config, progress:(GenerationStep)->Unit={}):List<NumberInfo> {
        require(input.size==50 && input.map{it.date}.distinct().size==50) { "Motorul acceptă EXACT 50 de extrageri" }
        val rows=input.sortedBy{it.date};val ws=config.windows
        progress(GenerationStep("Ferestre și istoric de rang",0,11))
        val hist=(40..50).map{end-> val rs=ws.map{w->ranks(counts(rows,end,w).map{it.toDouble()}.toDoubleArray())};ranks(DoubleArray(49){j->-rs.sumOf{it[j]}}).also{progress(GenerationStep("Ferestre și istoric de rang",end-39,11))}}
        val cur=hist.last();val freq=ws.map{counts(rows,50,it)};val f50=counts(rows,50,50);val rs=freq.map{ranks(it.map{v->v.toDouble()}.toDoubleArray())}
        val z=IntArray(49);cur.indices.sortedWith(compareBy<Int>{cur[it]}.thenBy{it}).forEachIndexed{i,j->z[j]=zone((i+1).toDouble())}
        progress(GenerationStep("Analiză și scoruri pentru numere",0,49))
        return (0..48).map{j->val v=hist[9][j]-cur[j];val v5=hist[5][j]-cur[j];val cc=rs.map{zone(it[j])};var age=1;for(k in 9 downTo 0){if(zone(hist[k][j])!=zone(cur[j]))break;age++};val changes=(1..10).count{zone(hist[it][j])!=zone(hist[it-1][j])}
            val components=listOf(if(abs(v)<=.5).22 else if(abs(v)<=3).08 else -.12,if(abs(v5)<=.5).18 else if(v5>3&&v5<=8).12 else if(abs(v5)>8)-.10 else 0.0,if(cc.all{it==0}).17 else if(cc.all{it==2})-.08 else 0.0,if(age>=8&&z[j]==0).06 else 0.0,if(changes<=1).08 else 0.0,if(z[j]==2&&v>0&&v<=3).10 else 0.0)
            var score=0.0;for(k in 0..5)score+=components[k]*config.weights[k]
            NumberInfo(j+1,cur[j],z[j],freq.map{it[j]},f50[j],v,v5,score).also{progress(GenerationStep("Analiză și scoruri pentru numere",j+1,49))}
        }
    }
    fun select(info:List<NumberInfo>, c:Config, seed:Long, random:Boolean=false, progress:(GenerationStep)->Unit={}):List<Candidate> {
        require(info.size==49);val rng=Lcg(seed);val seen=HashSet<List<Int>>();val pool=ArrayList<Candidate>(c.candidates);val points=info.associate{it.number to it.score}
        val prefix=if(random) "Control aleatoriu" else "Model statistic"
        val poolStage="$prefix · candidați unici"
        progress(GenerationStep(poolStage,0,c.candidates))
        while(pool.size<c.candidates){val t=rng.sample();if(seen.add(t)){pool.add(Candidate(t,t.sumOf{points.getValue(it)}/6,pool.size+1));if(pool.size%100==0||pool.size==c.candidates)progress(GenerationStep(poolStage,pool.size,c.candidates))}}
        if(!random)progress(GenerationStep("Clasificare candidați",0,pool.size))
        val ordered=if(random)pool else pool.sortedByDescending{it.score}
        if(!random)progress(GenerationStep("Clasificare candidați",pool.size,pool.size))
        val chosen=mutableListOf<Candidate>();val filterStage="$prefix · selecție cu suprapunere limitată"
        progress(GenerationStep(filterStage,0,c.count))
        for((i,x)in ordered.withIndex()){if(chosen.all{y->x.balls.count{it in y.balls}<=c.overlap}){chosen.add(x.copy(rank=i+1));progress(GenerationStep(filterStage,chosen.size,c.count))};if(chosen.size==c.count)break}
        return chosen
    }
    fun histogram(tickets:List<List<Int>>, result:Draw):IntArray {val a=IntArray(7);for(t in tickets)a[t.count{it in result.balls}]++;return a}
}

// Isolated from ranking: strictly parse the official latest-result block, not quotas or ads.
object OfficialLatest {
    fun parse(text:String):Draw {
        val clean=text.replace('\u00a0',' ').replace('\u202f',' ').replace(Regex("\\s+")," ")
        val re=Regex("Ergebnisse\\s+vom\\s+(?:Mittwoch|Samstag),?\\s+den\\s+(\\d{2}\\.\\d{2}\\.\\d{4})\\s+(\\d{1,2})\\s+(\\d{1,2})\\s+(\\d{1,2})\\s+(\\d{1,2})\\s+(\\d{1,2})\\s+(\\d{1,2})\\s+Superzahl\\s+([0-9])(?![0-9])",RegexOption.IGNORE_CASE)
        val draws=re.findAll(clean).map{m->
            val date=LocalDate.parse(m.groupValues[1],java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT))
            require(date.dayOfWeek in listOf(DayOfWeek.WEDNESDAY,DayOfWeek.SATURDAY))
            Draw(date,(2..7).map{m.groupValues[it].toInt()}.sorted(),m.groupValues[8].toInt())
        }.distinct().toList()
        require(draws.size==1){"Blocul oficial de rezultate nu a putut fi identificat fără ambiguitate"}
        return draws.single()
    }
    fun appendIfNext(rows:List<Draw>,draw:Draw):List<Draw> {
        require(rows.size==50)
        if(draw.date<=rows.last().date){rows.find{it.date==draw.date}?.let{DrawArchive.combine(it,draw)};return rows}
        require(draw.date==DrawArchive.next(rows.last().date)){"Sursa oficială are o rundă mai nouă, dar lipsesc runde intermediare"}
        return DrawArchive.merge(rows,listOf(draw))
    }
}

// Presentation only: highlight exact matches.
internal fun isExactMatch(number:Int, drawn:List<Int>):Boolean = number in drawn


// Presentation metadata only. Never used as input by RankEngine.select/analyze.
internal data class DrawZoneRecord(val date:LocalDate,val balls:List<Int>,val models:Map<String,List<Int>>)
internal object DrawZoneHistory {
    fun capture(old:List<Draw>,incoming:List<Draw>):List<DrawZoneRecord> {
        require(old.size==DrawArchive.LIMIT)
        var rolling=old.sortedBy{it.date}
        val records=mutableListOf<DrawZoneRecord>()
        val future=incoming.filter{it.date>rolling.last().date}.groupBy{it.date}.toSortedMap().values.map{group->group.fold(null as Draw?){a,b->DrawArchive.combine(a,b)}!!}
        for(d in future){
            if(DrawArchive.next(rolling.last().date)==d.date && rolling.zipWithNext().all{(a,b)->DrawArchive.next(a.date)==b.date}){
                val models=Config.presets.associate{c->val zones=RankEngine.analyze(rolling,c).associate{it.number to it.zone};c.model to d.balls.sorted().map{zones.getValue(it)}}
                records.add(DrawZoneRecord(d.date,d.balls.sorted(),models))
                if(records.size>DrawArchive.LIMIT)records.removeAt(0)
            }
            rolling=DrawArchive.merge(rolling,listOf(d))
        }
        return records
    }
}
internal fun zoneCounts(balls:List<Int>,zones:Map<Int,Int>):List<Int> = (0..2).map{z->balls.count{zones[it]==z}}
