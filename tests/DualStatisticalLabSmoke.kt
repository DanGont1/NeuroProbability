package com.neuroprobability
import java.time.LocalDate
import kotlin.random.Random
import java.io.StringWriter
fun main(){
    // Fixtures are only for automated software tests; no synthetic experiment is available in the app.
    val random=Random(448);val rows=List(200){i->Draw(LocalDate.of(2020,1,1).plusDays(i.toLong()),(1..49).shuffled(random).take(6).toSet(),setOf(i%10))}
    check(DualStatisticalLab.select(rows,200).size==200);check(runCatching{DualStatisticalLab.select(rows.reversed(),200)}.isFailure)
    check(runCatching{DualStatisticalLab.select(rows,300)}.isFailure)
    fun first(input:List<Draw>):String {val w=StringWriter();var done=0;val result=runCatching{DualStatisticalLab.run(input,200,writer=w,progress={n,_,_->done=n},cancel={done>=1})};check(result.isFailure&&done==1);return w.toString().substringAfter("\"rounds\":[")}
    val a=first(rows);val later=rows.mapIndexed{i,d->if(i>100)d.copy(numbers=(1..6).toSet()) else d};check(a==first(later));check(a==first(rows.map{it.copy(extra=setOf((it.extra.single()+1)%10))}))
    val older=rows.mapIndexed{i,d->if(i<50)d.copy(numbers=(1..6).toSet()) else d};val b=first(older)
    fun m50(v:String)=v.substringAfter("\"teams\":[").substringBefore("},{\"team\":\"M100\"")
    check(m50(a)==m50(b));check(a!=b)
    check(a.contains("\"source_index_1_based\":101"));check(a.contains("\"tickets\":12,\"positions\":72"))
    println("PASS dual: first-round future invariance, Superzahl invariance, M50 older-data invariance, chronological validation, cancellation")
    // Full JSON audit optionally invoked outside CI; keep the normal workflow fast.
    val target=System.getenv("NP_DUAL_TEST_JSON")
    if(target!=null){val out=java.io.File(target).bufferedWriter();val r=out.use{DualStatisticalLab.run(rows,200,writer=it,source="software_test_fixture")};check(r.rounds==100&&r.start==rows[100].date&&r.end==rows.last().date);println(r.summary)}
}
