package com.neuroprobability
import java.io.*
import java.time.LocalDate
fun main(){for(g in Game.values()){
 val d=LocalDate.of(2026,1,1);val x=if(g==Game.EURO)setOf(1,12) else setOf(0)
 val row=Draw(d,(1..g.drawn).toSet(),x);val a=Archive(g);a.merge(listOf(row.copy(extra=emptySet())));a.merge(listOf(row));check(a.draws.single()==row);check(a.parse(a.csv()).single()==row)
 val l=Lab(g);l.prepare(d,emptyList());val decisions=l.engine.agents.map{it.last};val ex=l.extra.agents.map{it.last};val b=ByteArrayOutputStream();l.save(b);val r=Lab.restore(g,ByteArrayInputStream(b.toByteArray()));check(r.target==d && r.engine.pending);check(r.engine.agents.map{it.last}==decisions);check(r.extra.agents.map{it.last}==ex);check(!r.resolve(row.copy(date=d.plusDays(1))));check(r.resolve(row));check(!r.resolve(row));check(r.engine.round==1&&r.extra.agents.all{it.rounds==1});val h=Lab(g);h.step(row,emptyList());check(h.engine.round==1 && h.history.size==1);println("LAB OK $g")
}}
