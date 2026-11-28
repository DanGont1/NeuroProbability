package com.neuroprobability

import java.time.LocalDate
import kotlin.math.abs

/** Read-only verification against the stored archive; does not modify trained agents. */
object Integrity {
    private val token = Regex("([AE]\\d+):(\\d+)([✓×])")
    private val labels = listOf("F10", "F25", "F50", "F100", "F500", "F total", "Absență", "Serie")
    data class Report(val checked:Int,val decisions:Int,val missing:Int,val errors:List<String>)
    fun describe(a:Agent):String = a.strategy.indices.sortedByDescending { abs(a.strategy[it]) }.take(3).joinToString(" · ") { i ->
        "${labels[i]} ${String.format(java.util.Locale.US,"%+.2f",a.strategy[i])}"
    }
    fun verify(game:Game, history:List<String>, archive:List<Draw>):Report {
        val byDate=archive.associateBy { it.date }; val errors=mutableListOf<String>(); var checked=0;var decisions=0;var missing=0;var previous:LocalDate?=null
        for(row in history){
            val date=runCatching{LocalDate.parse(row.substringBefore(':'))}.getOrNull()
            if(date==null){errors.add("Dată invalidă: ${row.take(30)}");continue}
            if(previous!=null && date<=previous)errors.add("$date: ordine cronologică invalidă")
            previous=date
            val draw=byDate[date];if(draw==null){missing++;continue};checked++
            val matches=token.findAll(row).toList();if(matches.none{it.groupValues[1].startsWith('A')})errors.add("$date: decizii principale lipsă")
            val names=mutableSetOf<String>()
            for(m in matches){val name=m.groupValues[1];val n=m.groupValues[2].toIntOrNull();val extra=name.startsWith('E');val range=if(!extra)1..game.size else if(game==Game.EURO)1..12 else 0..9
                if(!names.add(name))errors.add("$date: agent duplicat $name")
                if(n==null || n !in range){errors.add("$date: $name număr invalid");continue}
                if(extra&&draw.extra.isEmpty()){errors.add("$date: $name fără rezultat extra în bază");continue}
                decisions++;val actual=n in (if(extra)draw.extra else draw.numbers)
                if(actual!=(m.groupValues[3]=="✓"))errors.add("$date: $name evaluare inconsistentă")
            }
        }
        return Report(checked,decisions,missing,errors)
    }
}
