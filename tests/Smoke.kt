import com.neuroprobability.*
fun main(){for(g in Game.entries){val e=Engine(g,123);repeat(1000){e.simulate();check(e.agents.map{it.last!!.number}.distinct().size==9);check(e.lastDraw.size==g.drawn);check(e.agents.all{it.rounds==e.round && it.weights.all{w->w in 0.5..2.0}})};println("$g: 1000 rounds OK")}}
