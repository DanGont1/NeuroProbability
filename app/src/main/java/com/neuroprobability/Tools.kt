package com.neuroprobability

import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.random.Random

object ExperimentTools {
    fun validDay(g:Game,d:LocalDate)=d.dayOfWeek.value in (if(g==Game.EURO) listOf(2,5) else listOf(3,6))
    fun nextDate(g:Game,today:LocalDate):LocalDate {var d=today.plusDays(1);while(!validDay(g,d))d=d.plusDays(1);return d}
    // Same-day preparation only before noon in Berlin; otherwise wait for that draw.
    fun automaticTarget(g:Game,now:ZonedDateTime,last:LocalDate):LocalDate? {
        val today=now.toLocalDate()
        val previous=generateSequence(today.minusDays(1)){it.minusDays(1)}.first{validDay(g,it)}
        if(last<previous || last>today)return null
        if(validDay(g,today)&&last<today)return if(now.hour<12)today else null
        return nextDate(g,today)
    }
    fun patterns(values:Collection<Int>):List<String>{val a=values.distinct().sorted();if(a.size<3)return emptyList();val gaps=a.zipWithNext{u,v->v-u};return buildList{if(gaps.all{it==1})add("Consecutive");if(gaps.distinct().size==1)add("Progresie aritmetică");if(a.map{it%10}.distinct().size==1)add("Terminații identice");if(a.all{it%10==0})add("Multipli de 10")}}
    // Filter only the displayed experimental subsets, never the recorded decisions.
    fun subsets(values:List<Int>,count:Int,filtered:Boolean,limit:Int=5):List<List<Int>> {
        val pool=values.distinct();if(pool.size<count||limit<=0)return emptyList()
        val results=linkedSetOf<List<Int>>()
        for(offset in pool.indices){val group=List(count){pool[(offset+it)%pool.size]}.sorted();if(!filtered||patterns(group).isEmpty())results.add(group);if(results.size>=limit)break}
        return results.toList()
    }
    fun trend(history:List<String>):List<Double> = history.mapNotNull{row->val main=row.substringBefore("|");val hits=main.count{it=='✓'};val all=hits+main.count{it=='×'};if(all==0)null else hits.toDouble()/all}.chunked(25).map{it.average()}
    data class Score(val actual:Double,val control:Double)
    fun compare(g:Game,history:List<String>,draws:List<Draw>):List<Score>{
        val byDate=draws.associateBy{it.date.toString()}
        return history.mapNotNull{row->val draw=byDate[row.substringBefore(':')]?:return@mapNotNull null;val main=row.substringBefore('|');val hits=main.count{it=='✓'};val n=hits+main.count{it=='×'};if(n==0)return@mapNotNull null
            val rng=Random(draw.date.toEpochDay().toInt() xor (g.ordinal+7421));val group=if(n>g.size)27 else n;var count=0;var left=n;while(left>0){val k=minOf(group,left);count+=(1..g.size).shuffled(rng).take(k).count{it in draw.numbers};left-=k};Score(hits.toDouble()/n,count.toDouble()/n)
        }.chunked(25).map{Score(it.map{r->r.actual}.average(),it.map{r->r.control}.average())}
    }
}
