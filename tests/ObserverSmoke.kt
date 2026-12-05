package com.neuroprobability
import java.io.File
fun main(){
    val base=File("app/src/main/assets/modern_ordered.csv").useLines{DrawArchive.parse(it)};check(base.size==50)
    val target=DrawArchive.next(base.last().date);val r=Draw(target,listOf(1,2,3,4,5,6),0);val alternative=Draw(target,listOf(44,45,46,47,48,49),9)
    val variants=ObserverDesign.variants();check(variants.size==13&&variants.map{it.second}.distinct().size==13)
    check((0..6).flatMap{h->listOf(false,true).map{ObserverCore.category(h,it)}}.filterNotNull().sorted()==(0..8).toList())
    val before=Config.presets.map{c->RankEngine.select(RankEngine.analyze(base,c),c,123L)}
    val a=ObserverCore.evaluate(base,r);val b=ObserverCore.evaluate(base,alternative)
    check(a.size==4&&a.map{it.windows}==Config.presets.map{it.windows});check(a.all{it.trials.size==13&&it.analysis.size==59&&it.observed.size==7})
    for((m1,m2) in a.zip(b))for((x,y) in m1.trials.zip(m2.trials)){
        check(x.complete&&y.complete&&x.evidence.size==10&&x.hits.sum()<=10&&x.control.sum()<=10)
        // Main selections and auxiliary digits cannot depend on the result being evaluated.
        check(x.evidence.map{it.split(" · ").take(2).joinToString().replace("*","")}==y.evidence.map{it.split(" · ").take(2).joinToString().replace("*","")})
    }
    check(runCatching{ObserverCore.evaluate(base.drop(1),r)}.isFailure)
    check(runCatching{ObserverCore.evaluate(base,r.copy(date=DrawArchive.next(target)))}.isFailure)
    check(runCatching{ObserverCore.evaluate(base,r.copy(sz=null))}.isFailure)
    check(before==Config.presets.map{c->RankEngine.select(RankEngine.analyze(base,c),c,123L)})
    println("DE: 4 windows × 13 fixed configurations; 9 exclusive categories; 50-row boundary; no result leakage; production unchanged; synthetic outcomes only.")
}
