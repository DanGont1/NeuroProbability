#!/usr/bin/env python3
"""Maintain the tracked active CSV with exactly 50 draws; never write a full archive."""
import csv, io, os, sys, tempfile
from pathlib import Path
from datetime import date, datetime, time
from zoneinfo import ZoneInfo
from urllib.request import urlopen, Request

PATH = Path(__file__).resolve().parents[1] / 'app/src/main/assets/modern_ordered.csv'
SOURCE = 'https://raw.githubusercontent.com/daowa89/lottery-archive/main/de/lotto_6aus49/results.csv'
HEADER = ['date', 'ball_1', 'ball_2', 'ball_3', 'ball_4', 'ball_5', 'ball_6', 'superzahl']
NOW = datetime.now(ZoneInfo('Europe/Berlin'))

def add(rows, fields):
    if not fields or not fields[0] or fields[0].strip('\ufeff') == 'date':
        return
    d = date.fromisoformat(fields[0])
    if d < date(2023,1,18):
        return
    if len(fields) not in (7,8): raise ValueError(f'Invalid columns: {d}')
    balls = tuple(sorted(map(int, fields[1:7])))
    sz = int(fields[7]) if len(fields)==8 and fields[7].strip() else None
    if len(set(balls)) != 6 or min(balls)<1 or max(balls)>49 or (sz is not None and not 0<=sz<=9):
        raise ValueError(f'Invalid draw: {d}')
    if d>NOW.date() or (d==NOW.date() and NOW.time()<time(17,0)):
        raise ValueError(f'Future or pre-cutoff draw: {d}')
    if d in rows:
        b,s=rows[d]
        if b!=balls or (s is not None and sz is not None and s!=sz):
            raise ValueError(f'Conflicting draw: {d}')
        if sz is None: sz=s
    rows[d]=(balls,sz)
    if len(rows)>50: del rows[min(rows)]

def main():
    rows={}
    with PATH.open(newline='',encoding='utf-8-sig') as f:
        for fields in csv.reader(f): add(rows,fields)
    if len(rows)!=50: raise ValueError('Existing CSV must contain 50 distinct draws')
    manual=os.environ.get('MANUAL_DRAW','').strip()
    if manual:
        add(rows,next(csv.reader([manual])))
    else:
        req=Request(SOURCE,headers={'User-Agent':'NeuroProbability/6.0'})
        with urlopen(req,timeout=40) as raw:
            for fields in csv.reader(io.TextIOWrapper(raw,encoding='utf-8-sig',newline='')): add(rows,fields)
    assert len(rows)==50
    fd,tmp=tempfile.mkstemp(dir=PATH.parent,suffix='.tmp')
    try:
        with os.fdopen(fd,'w',encoding='utf-8',newline='') as f:
            w=csv.writer(f,lineterminator='\n');w.writerow(HEADER)
            for d,(balls,sz) in sorted(rows.items()):w.writerow([d,*balls,'' if sz is None else sz])
        os.chmod(tmp,0o644);os.replace(tmp,PATH)
    finally:
        if os.path.exists(tmp):os.unlink(tmp)
    print(f'50 draws: {min(rows)} — {max(rows)}')

if __name__=='__main__':main()
