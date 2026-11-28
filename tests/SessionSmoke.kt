package com.neuroprobability
import java.time.LocalDate
fun main(){for(g in Game.values()){
    val l=Lab(g);val d=Draw(LocalDate.of(2026,1,1),(1..g.drawn).toSet(),if(g==Game.EURO)setOf(1,2)else setOf(0));check(Session.remaining(l,listOf(d))==1);l.step(d,emptyList());check(Session.remaining(l,listOf(d))==0);check(Session.windows(g,l.history).all{it.decisions==9});check(Session.misses(g,l.history.last(),d).size==Session.windows(g,l.history).first().decisions-Session.windows(g,l.history).first().hits+Session.windows(g,l.history,true).first().decisions-Session.windows(g,l.history,true).first().hits)
    check(l.traces.size==1 && l.traces.single().contains("înainte de evaluare"))
    val bytes=java.io.ByteArrayOutputStream();l.save(bytes);val restored=Lab.restore(g,bytes.toByteArray().inputStream());check(restored.traces==l.traces)
    val active=Lab(g);active.prepare(d.date,listOf(),10,false);check(active.pendingSets.size==10);val pending=java.io.ByteArrayOutputStream();active.save(pending);val recovered=Lab.restore(g,pending.toByteArray().inputStream());check(recovered.pendingSets==active.pendingSets);check(recovered.resolve(d));check(recovered.setHistory.size==1&&recovered.pendingSets.isEmpty());check(recovered.traces.size==1);check(!recovered.resolve(d))
    val e=Engine(g);e.expand();e.expand();e.contract();check(e.agents.size==27);e.contract();check(e.agents.size==9)
    val sets=RecordedSets.build((1..9).toList(),g.drawn,10,false);check(sets.size==10&&sets.distinct().size==10);check(RecordedSets.build((1..g.drawn).toList(),g.drawn,10,true).isEmpty())
    fun rows(n:Int,hit:(Int)->Boolean)=List(100){"2026-01-01: "+(1..n).joinToString(" "){i->"A$i:$i${if(hit(i))"✓" else "×"}"}}
    check(EvolutionController.review(g,rows(9){false},9,100).action==EvolutionController.Action.EXPAND)
    check(EvolutionController.review(g,rows(27){it<=9},27,100).action==EvolutionController.Action.CONTRACT)
    check(EvolutionController.review(g,rows(9){false},9,99).action==EvolutionController.Action.HOLD)
};println("Session smoke PASS")}
