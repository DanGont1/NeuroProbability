package com.neuroprobability

import java.time.LocalDate
import kotlin.math.sqrt

/** Descriptive evaluation. Never changes agent weights or recorded selections. */
object Audit {
    data class AgentResult(val name:String,val hits:Int,val rounds:Int){
        val rate get()=if(rounds==0)0.0 else hits.toDouble()/rounds
        fun interval():Pair<Double,Double>{
            if(rounds==0)return 0.0 to 1.0
            val z=1.959963984540054;val n=rounds.toDouble();val d=1+z*z/n
            val center=(rate+z*z/(2*n))/d
            val radius=z*sqrt(rate*(1-rate)/n+z*z/(4*n*n))/d
            return (center-radius).coerceIn(0.0,1.0) to (center+radius).coerceIn(0.0,1.0)
        }
    }
    data class Summary(val rounds:Int,val decisions:Int,val hits:Int,val expected:Double,val histogram:Map<Int,Int>,val agents:List<AgentResult>,val malformed:Int){
        val rate get()=if(decisions==0)0.0 else hits.toDouble()/decisions
    }
    private val token=Regex("([AE]\\d+):(\\d+)([✓×])")
    fun summarize(game:Game,history:List<String>,extra:Boolean=false,limit:Int=Int.MAX_VALUE):Summary{
        require(limit>=0)
        val prefix=if(extra) 'E' else 'A';val totals=mutableMapOf<String,Pair<Int,Int>>();val hist=sortedMapOf<Int,Int>();var rounds=0;var hits=0;var decisions=0;var malformed=0
        for(row in history.takeLast(limit)){
            val part=if(extra)row.split('|').getOrNull(1).orEmpty() else row.substringBefore('|')
            if(extra&&(part.isBlank()||part.contains("indisponibil",true)))continue
            val matches=token.findAll(part).filter{it.groupValues[1].first()==prefix}.toList()
            if(matches.isEmpty()||matches.map{it.groupValues[1]}.distinct().size!=matches.size){malformed++;continue}
            var correct=0
            for(m in matches){val name=m.groupValues[1];val hit=if(m.groupValues[3]=="✓")1 else 0;val prev=totals[name]?: (0 to 0);totals[name]=(prev.first+hit) to (prev.second+1);correct+=hit}
            rounds++;decisions+=matches.size;hits+=correct;hist[correct]=(hist[correct]?:0)+1
        }
        val p=if(extra){if(game==Game.EURO)2.0/12 else 0.1}else game.drawn.toDouble()/game.size
        val agents=totals.map{(name,v)->AgentResult(name,v.first,v.second)}.sortedWith(compareByDescending<AgentResult>{it.interval().first}.thenByDescending{it.rounds}.thenBy{it.name})
        return Summary(rounds,decisions,hits,decisions*p,hist,agents,malformed)
    }
    data class Coverage(val total:Int,val missingExtra:Int,val recentGaps:List<LocalDate>,val wrongWeekdays:List<LocalDate>)
    fun coverage(game:Game,rows:List<Draw>,today:LocalDate=LocalDate.now()):Coverage{
        val dates=rows.map{it.date}.toSet();val end=rows.maxOfOrNull{it.date};val start=rows.minOfOrNull{it.date};val recent=if(start==null||end==null)emptyList()else generateSequence(maxOf(start,end.minusDays(90))){it.plusDays(1)}.takeWhile{it<=minOf(end,today)}.filter{ExperimentTools.validDay(game,it)}.toList()
        val gaps=recent.filter{it !in dates};val wrong=rows.filter{it.date in (today.minusDays(90)..today)&&!ExperimentTools.validDay(game,it.date)}.map{it.date}
        return Coverage(rows.size,rows.count{it.extra.size!=(if(game==Game.EURO)2 else 1)},gaps,wrong)
    }
}
