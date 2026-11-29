package com.neuroprobability

/** Bounded chronological research experiment; the incumbent is never mutated. */
object EvolutionSandbox {
    data class Result(val baselineSize:Int,val candidateSize:Int,val firstDelta:Double,val secondDelta:Double,val accepted:Boolean,val model:Engine?,val reason:String)
    fun validate(game:Game,rows:List<Draw>,currentSize:Int,candidateSize:Int,seed:Int=7421,cancel:()->Boolean={false}):Result {
        require(currentSize in 1..Engine.MAX_RECORD_AGENTS&&candidateSize in 1..Engine.MAX_RECORD_AGENTS)
        require(rows.zipWithNext().all{(a,b)->a.date<b.date})
        if(rows.size<240)return Result(currentSize,candidateSize,0.0,0.0,false,null,"Minimum 240 extrageri pentru validare")
        val sample=rows.takeLast(400);val warm=sample.size-120
        fun fresh(n:Int):Engine=Engine(game,seed).also{it.resize(n)}
        val baseline=fresh(currentSize);val challenger=fresh(candidateSize)
        // Experimental specialization: distinct factor/sign families compete against an unchanged control.
        challenger.agents.forEachIndexed{i,a->
            val factor=i%a.strategy.size
            val sign=if((i/a.strategy.size)%2==0)1.0 else -1.0
            a.strategy[factor]=(a.strategy[factor]+sign*0.2).coerceIn(-0.8,0.8)
        }
        val differences=mutableListOf<Double>()
        for(i in sample.indices){
            if(cancel())return Result(currentSize,candidateSize,0.0,0.0,false,null,"Validare întreruptă; nicio modificare")
            val profile=Profile(game,sample.subList(0,i));val draw=sample[i].numbers
            fun step(e:Engine):Double{val decisions=e.propose(profile);val score=decisions.count{it.number in draw}.toDouble()/decisions.size;e.evaluate(draw);return score}
            val a=step(baseline);val b=step(challenger);if(i>=warm)differences.add(b-a)
        }
        val first=differences.take(60).average();val second=differences.takeLast(60).average()
        val accepted=first>0.02&&second>0.02&&Research.health(challenger).isEmpty()
        val msg="Validare izolată: $currentSize → $candidateSize · Δ60/60: ${"%.2f".format(java.util.Locale.US,first*100)} / ${"%.2f".format(java.util.Locale.US,second*100)} pp · ${if(accepted)"acceptată experimental" else "respinsă; configurația păstrată"}"
        return Result(currentSize,candidateSize,first,second,accepted,if(accepted)challenger else null,msg)
    }
}
