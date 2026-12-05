package com.neuroprobability
import java.time.LocalDate
fun main(){
    fun line(n:Long)=BalanceCore.Line(1200L,1200L+n,emptyMap())
    fun day(i:Int,lines:Map<Int,BalanceCore.Line>)=WalletCore.Day(LocalDate.of(2026,1,1).plusDays(i.toLong()).toString(),lines)
    val empty=WalletCore.build(emptyList());check(empty.values.all{it.confirmed==100000L&&it.rounds==0})
    val ds=(0..40).map{day(it,mapOf(0 to line(100),1 to line(-100),2 to line(0),3 to line(-200)))}
    val history=WalletCore.build(ds.reversed());check(history.groups.map{it.days.size}==listOf(20,20,1));check(history.groups.map{it.complete}==listOf(true,true,false))
    check(history.groups[0].after==history.groups[1].before&&history.groups[1].after==history.groups[2].before)
    check(history.values.map{it.confirmed}==listOf(104100L,95900L,100000L,91800L,91800L));check(history.total.rounds==41)
    val pending=BalanceCore.Line(1200L,0L,mapOf("3" to 1));val partial=WalletCore.build(listOf(day(0,mapOf(0 to pending,1 to line(300))),day(1,mapOf(0 to line(-200)))))
    check(partial.values[0]==WalletCore.Value(99800L,1,2));check(partial.values[1]==WalletCore.Value(100300L,0,1));check(partial.total==WalletCore.Value(100100L,1,2));check(partial.values[2].rounds==0)
    check(partial.groups[0].steps[0][1].before.pending==1)
    check(WalletCore.build(ds.take(20)).groups.single().complete);check(WalletCore.build(ds.take(21)).groups.last().before==history.groups[0].after)
    check(runCatching{WalletCore.build(listOf(ds.first(),ds.first()))}.isFailure)
    for(prefix in listOf("NP","EJ","KN"))for(i in 1..4)check(WalletCore.modelIndex("$prefix-0$i / standard")==i-1)
    check(runCatching{WalletCore.modelIndex("KN-05")}.isFailure)
    val lotto=WalletCore.build(listOf(day(0,mapOf(0 to line(-310),1 to line(-1200),2 to line(-310),3 to line(290)))));check(lotto.total.confirmed==98470L)
    check(WalletCore.signed(100)=="+1,00 €");check(WalletCore.signed(-100)=="-1,00 €")
    println("WALLET OK: 41 dates / 20+20+1; carry-over; 4 independent balances and aggregate; pending; duplicate rejection; historical Lotto 984.70 EUR")
}
