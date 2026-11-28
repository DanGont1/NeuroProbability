package com.neuroprobability
import java.time.LocalDate
fun main(){for(g in Game.values()){
    val a=Research.replay(g,42,100);check(a==Research.replay(g,42,100));check(a.decisions==900);check(a.extraDecisions==100*(if(g==Game.EURO)2 else 1));check(Research.health(Engine(g)).isEmpty())
    val date=LocalDate.of(2026,1,1);val d=Draw(date,(1..g.drawn).toSet(),if(g==Game.EURO)setOf(1,2)else setOf(0));val hist=listOf("$date: A1:1✓ A2:49× | E1:${if(g==Game.EURO)1 else 0}✓")
    check(Research.decisionCsv(g,hist,emptyList(),listOf(d)).lines().any{it.endsWith("A1,1,1,1")});check(Research.digest(listOf(d))==Research.digest(listOf(d.copy(numbers=d.numbers.reversed().toSet()))));check(Research.trend(g,hist,false).label=="Date insuficiente");check(Research.trend(g,List(200){hist[0]},false).label.startsWith("Stabil"));println("RESEARCH OK $g")
}}
