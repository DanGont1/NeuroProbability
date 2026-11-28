package com.neuroprobability
import java.time.LocalDate
fun main(){
 for(g in Game.values()){
  val d=LocalDate.of(2026,1,2);val extra=if(g==Game.EURO)setOf(1,2)else setOf(0)
  val row=Draw(d,(1..g.drawn).toSet(),extra);val lab=Lab(g);lab.step(row,emptyList())
  val good=Integrity.verify(g,lab.history,listOf(row));check(good.checked==1&&good.errors.isEmpty()&&good.decisions==9+extra.size)
  val bad=Integrity.verify(g,listOf("$d: A1:1× A1:99✓"),listOf(row));check(bad.errors.size==3)
  check(Integrity.verify(g,lab.history,emptyList()).missing==1)
  check(Integrity.describe(lab.engine.agents.first()).isNotBlank())
  println("INTEGRITY PASS $g")
 }
}
