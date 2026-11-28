package com.neuroprobability
/** Recovery restores model parameters only; observed results are never rewritten. */
object GenerationRecovery {
    data class Review(val rollback:Boolean,val reason:String)
    fun inspect(active:Lab, previous:Lab, activationRound:Int):Review {
        if(active.game!=previous.game || active.target!=null || active.engine.pending || previous.engine.pending || previous.target!=null)
            return Review(false,"Stare incompatibilă sau sesiune activă")
        if(active.engine.round-activationRound<100 || active.history.size<100 || previous.history.size<100)
            return Review(false,"Minimum 100 evaluări după activare și 100 înainte")
        val current=active.history.takeLast(100)
        val old=previous.history.takeLast(100)
        fun compatible(rows:List<String>,n:Int)=rows.all{row->Regex("A(\\d+):\\d+([✓×])").findAll(row.substringBefore('|')).map{it.groupValues[1].toInt()}.toSet()==(1..n).toSet()}
        if(!compatible(current,active.engine.agents.size)||!compatible(old,previous.engine.agents.size))return Review(false,"Ferestre cu generații amestecate")
        fun rate(rows:List<String>)=Audit.summarize(active.game,rows).rate
        val earlier=rate(old);val first=rate(current.take(50));val second=rate(current.takeLast(50));val reference=active.game.drawn.toDouble()/active.game.size
        val yes=first+0.03<earlier&&second+0.03<earlier&&first<reference&&second<reference
        return Review(yes,"Comparație descriptivă: vechi ${fmt(earlier)}; nou ${fmt(first)} / ${fmt(second)}; ${if(yes)"prag de revenire atins" else "menține"}")
    }
    private fun fmt(x:Double)="%.2f%%".format(java.util.Locale.US,x*100)
    fun restoreParameters(active:Lab, previous:Lab){
        require(active.game==previous.game&&active.target==null&&previous.target==null&&!active.engine.pending&&!previous.engine.pending)
        active.engine.installValidated(previous.engine)
    }
}

/** Incremental chronological training, with cooperative cancellation and no duplicate dates. */
object HistoryBatch {
    fun run(lab:Lab, rows:List<Draw>, limit:Int, cancel:()->Boolean={false}):Int {
        require(limit>=0 && lab.target==null && !lab.engine.pending)
        require(rows.zipWithNext().all{(a,b)->a.date<b.date})
        val first=rows.count{lab.lastDate!=null && it.date<=lab.lastDate}
        var completed=0
        for(i in first until first+minOf(limit,rows.size-first)){
            if(cancel())break
            lab.step(rows[i],rows.subList(0,i));completed++
        }
        return completed
    }
}
