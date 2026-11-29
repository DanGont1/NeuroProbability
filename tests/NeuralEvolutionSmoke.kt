package com.neuroprobability
import java.time.LocalDate
import kotlin.random.Random
import kotlin.math.abs

fun main(){
    val g=Game.LOTTO;val rng=Random(81)
    // Unit-test fixtures only, not part of app/production analysis.
    val rows=List(130){i->Draw(LocalDate.of(2023,1,1).plusDays(i.toLong()),(1..49).shuffled(rng).take(6).toSet(),setOf(rng.nextInt(10)))}
    val start=rows[100].date;val modes=NeuralEvolution.lottoModes
    val a=NeuralEvolution.run(g,rows,start,30,5,2026)
    val changedExtras=rows.map{it.copy(extra=setOf((it.extra.single()+1)%10))}
    val noExtras=rows.map{it.copy(extra=emptySet())}
    val b=NeuralEvolution.run(g,changedExtras,start,30,5,2026)
    val c=NeuralEvolution.run(g,noExtras,start,30,5,2026)
    fun mainOnly(r:NeuralEvolution.Round)=r.copy(extraHits=0,randomExtra=0,extraEligibleSets=0,sets=r.sets.map{it.copy(extra=emptyList())})
    check(a.rounds.map(::mainOnly)==b.rounds.map(::mainOnly)&&a.rounds.map(::mainOnly)==c.rounds.map(::mainOnly));check(a.agents==b.agents&&a.agents==c.agents);check(a.checkpoint.substringBefore("Superzahl · 1 agent fix")==b.checkpoint.substringBefore("Superzahl · 1 agent fix")&&a.checkpoint.substringBefore("Superzahl · 1 agent fix")==c.checkpoint.substringBefore("Superzahl · 1 agent fix"))
    check(c.rounds.all{it.extraEligibleSets==0&&it.extraHits==0});check(a.rounds.sumOf{it.extraEligibleSets}==150);check(a.agents.all{it.extraDna.isEmpty()&&it.extraHits==0})
    println("PASS isolation: changed or absent Superzahl leaves every main round and brain unchanged")
    val changedMain=rows.map{it.copy(numbers=it.numbers.map{n->n%49+1}.toSet())};val d=NeuralEvolution.run(g,changedMain,start,30,5,2026)
    check(a.extraAudit==d.extraAudit);check(a.rounds.map{it.sets.map{t->t.extra}}==d.rounds.map{it.sets.map{t->t.extra}})
    println("PASS reverse isolation: changed main draws leave Superzahl results and state unchanged")
    val last=rows.last();val altered=rows.dropLast(1)+last.copy(numbers=(1..49).filter{it !in last.numbers}.take(6).toSet(),extra=setOf((last.extra.single()+1)%10))
    val e=NeuralEvolution.run(g,altered,start,30,5,2026)
    check(a.rounds.map{it.sets}==e.rounds.map{it.sets});check(a.rounds.dropLast(1)==e.rounds.dropLast(1));check(a.lastStats==e.lastStats)
    check(runCatching{NeuralEvolution.run(g,rows.reversed(),start,30,5)}.isFailure)
    check(runCatching{NeuralEvolution.run(g,rows,rows[50].date,10,5)}.isFailure)
    println("PASS chronological ordering, 100 warmup, current draw cannot change current choices or table")
    for(x in a.rounds){check(x.histogram.sum()==5&&x.randomHistogram.sum()==5&&x.allHistogram.sum()==5);check(x.histogram.withIndex().sumOf{it.index*it.value}==x.hits);check(x.randomHistogram.withIndex().sumOf{it.index*it.value}==x.randomHits);check(x.council.size<=15&&x.nextCouncil.size<=15);check(abs(x.councilWeights.values.sum()-1)<1e-9);check(abs(x.nextCouncil.values.sum()-1)<1e-9);check(x.windowCounts.values.sum()==x.population);check(x.sets.map{it.main}.distinct().size==5);check(x.sets.all{it.main.size==6&&it.extra.size==1&&it.extra.single() in 0..9})}
    check(a.agents.all{it.histogram.sum()==it.tickets&&it.histogram.withIndex().sumOf{v->v.index*v.value}==it.hits});check(a.agents.count{it.parents.isEmpty()}==10);check(a.rounds.take(14).all{it.metrics.accepted==0});check(a.lastStats.contains("Top 10 tripleți"));check(a.checkpoint.contains("Superzahl · 1 agent fix"));check(a.lastStats.contains("Tablou 100/100"))
    println("PASS histogram/council/weights/windows; p3+ = ${NeuralEvolution.threePlusProbability()}; window adoptions ${a.agents.sumOf{it.windowAdoptions}}")
    val part=NeuralEvolution.run(g,rows,start,12,5,2026);val continuation=NeuralEvolution.resumeLotto(rows,part,18)
    check(part.rounds+continuation.rounds==a.rounds);check(continuation.agents==a.agents);check(continuation.extraAudit==a.extraAudit);check(continuation.lastStats==a.lastStats);check(continuation.checkpoint==a.checkpoint);check(continuation.cumulativeRounds==30)
    check(runCatching{NeuralEvolution.resumeLotto(changedExtras,part,18)}.isFailure)
    check(runCatching{NeuralEvolution.resumeLotto(rows,part,19)}.isFailure)
    println("PASS checkpoint: 12 + 18 rounds exactly equal 30 uninterrupted rounds, changed historical data rejected")
    val fixed=rows.mapIndexed{i,d->if(i<100)d.copy(numbers=setOf(1,2,3,4,5,6))else d};val top=NeuralEvolution.run(g,fixed,start,1,5,2026)
    check(top.lastStats.contains("Top 10 perechi (apariții): 1-2 (50)"));check(top.lastStats.contains("Top 10 tripleți (apariții): 1-2-3 (100)"));println("PASS top counts for known test fixture")
    val windows=NeuralEvolution.lottoWindows;val w=NeuralEvolution.compare(g,rows,start,15,5,2026,1,variants=windows);check(w.summary.contains("W1")&&w.summary.contains("100/100")&&w.summary.contains("Seturi 0–6"));println(w.summary)
    val cmp=NeuralEvolution.compare(g,rows,start,15,5,2026,1,variants=modes);check(cmp.summary.contains("L5")&&cmp.summary.contains("Superzahl eligibile"));println(cmp.summary)
    val buf=java.io.ByteArrayOutputStream();java.io.ObjectOutputStream(buf).use{it.writeObject(a)};val restored=java.io.ObjectInputStream(java.io.ByteArrayInputStream(buf.toByteArray())).use{it.readObject() as NeuralEvolution.Report};check(restored==a)
    println("PASS report serialization")
    val euro=Game.EURO;val er=Random(90);val eu=List(65){i->Draw(LocalDate.of(2023,1,1).plusDays(i.toLong()),(1..50).shuffled(er).take(5).toSet(),(1..12).shuffled(er).take(2).toSet())};val u=NeuralEvolution.run(euro,eu,eu[50].date,15,5);check(u.rounds.size==15&&u.rounds.all{it.sets.all{t->t.extra.size==2}});check(u.mode.startsWith("M9"));println("PASS separate Euro legacy mode")
}
