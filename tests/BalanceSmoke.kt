package com.neuroprobability
fun main(){
    fun checkLine(game:String,counts:Map<String,Int>,quotes:Map<String,Long>,paid:Long,net:Long){val a=BalanceCore.compute(BalanceCore.Model("test",40,counts),BalanceCore.stakes.getValue(game),quotes);check(a.complete&&a.received==paid&&a.net==net){a}}
    val ej=BalanceCore.seed("euro","2026-12-04",listOf(16,22,23,42,49),listOf(1,5))!!
    val h=MutableList(18){0};h[0]=30;h[5]=7;h[7]=2;h[8]=1
    checkLine("euro",BalanceCore.euroCounts(h),ej.amounts,13880,-8000+13880L)
    checkLine("keno",mapOf("0/10" to 2,"5/10" to 2,"6/10" to 2),BalanceCore.kenoQuotes(10),1800,-2200)
    checkLine("keno",mapOf("3/6" to 9,"4/6" to 2),BalanceCore.kenoQuotes(6),1300,-2700)
    check(BalanceCore.kenoCounts(6,listOf(1,8,20,9,2,0,0))==mapOf("3/6" to 9,"4/6" to 2))
    val lotto=BalanceCore.seed("lotto","2026-12-02",listOf(6,8,11,20,26,36),listOf(5))!!
    val l=BalanceCore.lottoCounts(listOf(0,0,4,3,2,1,0),listOf(0,0,1,1,1,0,0))
    check(l==mapOf("5" to 1,"4+SZ" to 1,"4" to 1,"3+SZ" to 1,"3" to 2,"2+SZ" to 1))
    val x=BalanceCore.compute(BalanceCore.Model("lotto",10,l),120,lotto.amounts);check(x.complete&&x.cost==1200L&&x.received==307480L){x}
    check(!BalanceCore.compute(BalanceCore.Model("unknown",10,mapOf("5+2" to 1)),200,ej.amounts).complete)
    check(!BalanceCore.compute(BalanceCore.Model("unknown",10,mapOf("10/10" to 1)),100,BalanceCore.kenoQuotes(10)).complete)
    check(!BalanceCore.compute(BalanceCore.Model("unknown",10,BalanceCore.lottoCounts(listOf(0,0,4,3,2,1,0),null)),120,lotto.amounts).complete)
    check(BalanceCore.compute(BalanceCore.Model("zero",10,emptyMap()),200,emptyMap()).net==-2000L)
    check(BalanceCore.money(-22_00)=="-22,00 €"&&BalanceCore.money(-1)=="-0,01 €")
    check(BalanceCore.seed("euro","2026-12-04",listOf(16,22,23,42,48),listOf(1,5))==null)
    val html="<h1>Eurojackpot-Zahlen vom Freitag, 04.12.2026</h1><p>Die Eurojackpot-Zahlen vom Freitag, 04.12.2026 lauten 16, 22, 23, 42 und 49, die Eurozahlen sind 1 und 5.</p><table><tr><th>Gewinnklasse</th><th>Richtige</th><th>Gewinner</th><th>Quote je Gewinn</th></tr>"+BalanceCore.euroClasses.mapIndexed{i,k->val q=ej.amounts[k];"<tr><td>Klasse ${i+1}</td><td>$k</td><td>${if(q==null)0 else 1}</td><td>${q?.let(BalanceCore::money)?:"unbesetzt"}</td></tr>"}.joinToString("")+"</table>"
    check(BalanceCore.parseArchive(html,"euro","2026-12-04",listOf(16,22,23,42,49),listOf(1,5),"fixture").amounts==ej.amounts)
    check(runCatching{BalanceCore.parseArchive(html,"euro","2026-12-01",listOf(16,22,23,42,49),listOf(1,5),"fixture")}.isFailure)
    check(runCatching{BalanceCore.parseArchive(html,"euro","2026-12-04",listOf(16,22,23,42,48),listOf(1,5),"fixture")}.isFailure)
    check(runCatching{BalanceCore.parseArchive(html.replace("Klasse 12","Klasse 11"),"euro","2026-12-04",listOf(16,22,23,42,49),listOf(1,5),"fixture")}.isFailure)
    println("BALANCE OK · KENO 10/6, EuroJackpot, LOTTO + SZ, missing payouts, date and result checks")
}
