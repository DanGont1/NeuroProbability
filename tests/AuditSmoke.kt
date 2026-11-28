package com.neuroprobability
import java.time.LocalDate
fun main(){
    val rows=listOf("2026-01-02: A1:1✓ A2:2× | E1:2✓ E2:3×", "2026-01-06: A1:2× A2:3× | Extra indisponibil", "2026-01-09: A1:1✓ A2:2✓ | E1:1× E2:2✓")
    val a=Audit.summarize(Game.EURO,rows);check(a.rounds==3&&a.decisions==6&&a.hits==3&&a.histogram==mapOf(0 to 1,1 to 1,2 to 1));check(a.agents.first().name=="A1")
    val e=Audit.summarize(Game.EURO,rows,true);check(e.rounds==2&&e.hits==2&&e.decisions==4);check(Audit.summarize(Game.EURO,rows,false,1).hits==2)
    check(Audit.summarize(Game.EURO,listOf("2026-01-02: A1:1✓ A1:2×")).malformed==1)
    val i=Audit.AgentResult("A1",5,10).interval();check(i.first in 0.23..0.24&&i.second in 0.76..0.77)
    val c=Audit.coverage(Game.EURO,listOf(Draw(LocalDate.of(2026,1,2),setOf(1,2,3,4,5)),Draw(LocalDate.of(2026,1,9),setOf(1,2,3,4,5),setOf(1,2))),LocalDate.of(2026,1,10));check(c.missingExtra==1&&c.recentGaps==listOf(LocalDate.of(2026,1,6)))
    println("AUDIT PASS")
}
