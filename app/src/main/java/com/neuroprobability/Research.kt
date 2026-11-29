package com.neuroprobability

import java.security.MessageDigest
import java.time.LocalDate
import kotlin.random.Random

/** Read-only research: never modifies selections, weights, or the live database. */
object Research {
    data class Window(val rounds:Int,val decisions:Int,val hits:Int){val rate get()=if(decisions==0)0.0 else hits.toDouble()/decisions}
    data class Trend(val recent:Window,val previous:Window,val label:String)
    private val token=Regex("([AE]\\d+):(\\d+)([✓×])")
    fun trend(game:Game,history:List<String>,extra:Boolean,window:Int=100):Trend {
        require(window>0)
        fun summarize(rows:List<String>):Window {val a=Audit.summarize(game,rows,extra);return Window(a.rounds,a.decisions,a.hits)}
        val eligible=history.filter{row->token.findAll(if(extra)row.split('|').getOrNull(1).orEmpty() else row.substringBefore('|')).any{it.groupValues[1].startsWith(if(extra)'E' else 'A')}}
        val recent=summarize(eligible.takeLast(window));val previous=summarize(eligible.dropLast(minOf(window,eligible.size)).takeLast(window))
        val label=if(recent.rounds<window||previous.rounds<window)"Date insuficiente" else if(recent.rate-previous.rate>0.01)"Creștere descriptivă" else if(previous.rate-recent.rate>0.01)"Scădere descriptivă" else "Stabil (diferență ≤ 1 pp)"
        return Trend(recent,previous,label)
    }
    fun digest(rows:List<Draw>):String {val canonical=rows.sortedBy{it.date}.joinToString("\n"){"${it.date}:${it.numbers.sorted().joinToString(",")}|${it.extra.sorted().joinToString(",")}"};return MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}}
    fun decisionCsv(game:Game, historical:List<String>, live:List<String>, archive:List<Draw>):String {
        val byDate=archive.associateBy{it.date.toString()}
        return buildString{appendLine("game,mode,date,agent,number,recorded_hit,verified_hit");for((mode,rows) in listOf("historical" to historical,"live" to live))for(row in rows){val date=row.substringBefore(':');if(runCatching{LocalDate.parse(date)}.isFailure)continue;val draw=byDate[date];for(m in token.findAll(row)){val id=m.groupValues[1];val n=m.groupValues[2].toIntOrNull()?:continue;val recorded=if(m.groupValues[3]=="✓")1 else 0;val values=if(id.startsWith('E'))draw?.extra?.takeIf{it.isNotEmpty()} else draw?.numbers;val verified=values?.let{if(n in it)1 else 0};appendLine("${game.name},$mode,$date,$id,$n,$recorded,${verified?:""}")}}}
    }
    data class Replay(val seed:Int,val rounds:Int,val decisions:Int,val hits:Int,val extraDecisions:Int,val extraHits:Int)
    /** Fixed-seed synthetic experiment from a clean engine. No production state touched. */
    fun replay(game:Game,seed:Int,rounds:Int):Replay {
        require(rounds in 1..10000);val engine=Engine(game,seed);val extra=ExtraPool(game,seed xor 0x1234);val rng=Random(seed xor 0x6a09e667)
        repeat(rounds){engine.simulate();extra.propose(emptyList());val range=if(game==Game.EURO)1..12 else 0..9;extra.evaluate(range.shuffled(rng).take(extra.agents.size).toSet())}
        return Replay(seed,rounds,engine.agents.sumOf{it.rounds},engine.agents.sumOf{it.hits},extra.agents.sumOf{it.rounds},extra.agents.sumOf{it.hits})
    }
    fun health(engine:Engine):List<String> = buildList {
        if(engine.round<0)add("Contor negativ")
        if(engine.agents.size !in 1..Engine.MAX_RECORD_AGENTS)add("Dimensiune rețea invalidă")
        if(engine.agents.map{it.id}.distinct().size!=engine.agents.size)add("ID-uri duplicate")
        for(a in engine.agents){if(a.hits !in 0..a.rounds||a.rounds>engine.round)add("A${a.id}: scor invalid");if(a.weights.any{!it.isFinite()||it !in 0.5..2.0}||a.edges.any{r->r.any{!it.isFinite()||it !in 0.5..2.0}}||a.strategy.any{!it.isFinite()||it !in -0.8..0.8})add("A${a.id}: parametri invalizi")}
    }
}
