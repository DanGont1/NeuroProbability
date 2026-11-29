package com.neuroprobability
import java.time.LocalDate
import java.io.StringWriter
fun main(){
    val rows=List(500){i->Draw(LocalDate.of(2020,1,1).plusDays(i.toLong()),(1..6).toSet(),setOf(i%10))}
    fun run(r:List<Draw>):Pair<SignalResearch.Outcome,String>{val w=StringWriter();val v=SignalResearch.run(r,500,writer=w,source="software_test_fixture");return v to w.toString()}
    val (v,a)=run(rows);check(v.validated>0);check(v.count==500)
    check(a==run(rows.map{it.copy(extra=setOf((it.extra.single()+1)%10))}).second)
    val later=rows.mapIndexed{i,d->if(i>=300)d.copy(numbers=(44..49).toSet()) else d};val b=run(later).second
    val re=Regex("\\\"discovery\\\":(\\{[^}]+\\})");check(re.findAll(a).map{it.value}.toList().let{it.isNotEmpty()&&it==re.findAll(b).map{it.value}.toList()})
    check(runCatching{SignalResearch.select(rows.reversed(),500)}.isFailure)
    check(runCatching{SignalResearch.run(rows,500,writer=StringWriter(),cancel={true})}.isFailure)
    println("PASS Signal Research: positive control, future-invariant discovery, Superzahl invariance, chronological guard, cancellation")
    val file=System.getenv("NP_SIGNAL_DRAWS");val out=System.getenv("NP_SIGNAL_JSON")
    if(file!=null&&out!=null){val input=java.io.File(file).readLines().filter{it.isNotBlank()}.map{l->val p=l.split(',');Draw(LocalDate.parse(p[0]),p.drop(1).map{it.toInt()}.toSet())};val result=java.io.File(out).bufferedWriter().use{SignalResearch.run(input,500,writer=it,source="user_export_dual_500")};println(result.summary)}
}
