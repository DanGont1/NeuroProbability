package com.neuroprobability

fun main() {
    val b = PerformanceStats.scoreBounds((0..48).map { it.toDouble() })!!
    check(b == (2.5 to 45.5))
    check(PerformanceStats.index(2.5,b)==0 && PerformanceStats.index(45.5,b)==100)
    check(PerformanceStats.index(24.0,b)==50)
    check(PerformanceStats.index(1.0,PerformanceStats.scoreBounds(List(49){1.0}))==null)
    check(PerformanceStats.index(Double.NaN,b)==null)
    check(PerformanceStats.scoreBounds(List(48){0.0})==null)
    val hits = (0..6).flatMap { h -> List(3){h} }
    val matches = List(7){listOf(true,false,null)}.flatten()
    val tally = PerformanceStats.tally(hits,matches)
    check(tally.total==21 && tally.successes==13 && tally.unknownTwo==1)
    check(tally.counts==listOf(1,1,1,1,1,6,1,1))
    check(tally.plus(tally).successes==26 && tally.plus(tally).total==42)
    check(PerformanceStats.empty.plus(tally)==tally)
    check(PerformanceStats.tally(listOf(0,1,2),listOf(true,true,false)).successes==0)
    check(PerformanceStats.tally(listOf(2,3,4),listOf(null,null,null)).successes==2)
    println("OK: score bounds, flat/invalid scores, all 21 hit/SZ cases, unknown SZ, no double count, aggregation")
}
