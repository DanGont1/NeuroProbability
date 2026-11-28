package com.neuroprobability
import java.io.ByteArrayOutputStream
import java.time.LocalDate
fun main(){for(g in Game.values()){
    val rows=List(12){i->Draw(LocalDate.of(2022,4,1).plusDays(i.toLong()),(1..g.drawn).toSet(),if(g==Game.EURO)setOf(1,2)else setOf(0))}
    val batch=Lab(g);check(HistoryBatch.run(batch,rows,5)==5);check(HistoryBatch.run(batch,rows,20){true}==0);check(HistoryBatch.run(batch,rows,20)==7);check(HistoryBatch.run(batch,rows,20)==0);check(batch.engine.round==12&&batch.lastDate==rows.last().date);val auxIds=batch.extra.agents.map{it.stableId};val savedBatch=ByteArrayOutputStream().also{batch.save(it)};check(Lab.restore(g,savedBatch.toByteArray().inputStream()).extra.agents.map{it.stableId}==auxIds)
    val e=Engine(g,123);repeat(110){e.simulate()};check(e.agents.all{it.window(25).second==25&&it.window(100).second==100&&it.learningGain() in 0.75..1.25});val ids=e.agents.map{it.stableId};e.expand();check(e.agents.take(9).map{it.stableId}==ids);check(e.agents.map{it.stableId}.distinct().size==27)
    val b=ByteArrayOutputStream();e.save(b);val restored=Engine.restore(b.toByteArray().inputStream());check(restored.agents.map{it.stableId}==e.agents.map{it.stableId});check(restored.agents.zip(e.agents).all{(a,b)->a.window(25)==b.window(25)&&a.window(100)==b.window(100)});restored.contract();check(restored.agents.map{it.stableId}==ids)
    val old=Lab(g);val now=Lab(g);old.engine.expand();repeat(100){now.engine.simulate();old.engine.simulate()}
    fun record(i:Int,n:Int,hit:Boolean)="${LocalDate.of(2022,1,1).plusDays(i.toLong())}: "+(1..n).joinToString(" "){"A$it:$it${if(hit)"✓" else "×"}"}
    repeat(100){i->old.history.add(record(i,27,true));now.history.add(record(i+100,9,false))}
    check(GenerationRecovery.inspect(now,old,0).rollback);check(!GenerationRecovery.inspect(now,old,99).rollback)
    val hist=now.history.toList();val round=now.engine.round;GenerationRecovery.restoreParameters(now,old);check(now.history==hist&&now.engine.round==round&&now.engine.agents.size==27&&now.engine.agents.all{it.rounds==0});check(now.engine.agents.first().weights.contentEquals(old.engine.agents.first().weights))
    now.prepare(LocalDate.of(2027,1,1),emptyList());check(runCatching{GenerationRecovery.restoreParameters(now,old)}.isFailure)
};println("GenerationRecovery PASS")}
