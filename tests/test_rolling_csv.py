import importlib.util, tempfile, shutil, os, csv
from pathlib import Path
from datetime import datetime, date, time, timedelta
from zoneinfo import ZoneInfo
root=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('updater',root/'scripts/update_csv.py')
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
with tempfile.TemporaryDirectory() as td:
    m.PATH=Path(td)/'active.csv'
    shutil.copyfile(root/'app/src/main/assets/modern_ordered.csv',m.PATH)
    with m.PATH.open() as f: initial=list(csv.reader(f))
    assert len(initial)==51
    target=date.fromisoformat(initial[-1][0])+timedelta(days=1)
    while target.weekday() not in (2,5): target+=timedelta(days=1)
    m.NOW=datetime.combine(target+timedelta(days=1),time(12),ZoneInfo('Europe/Berlin'))
    os.environ['MANUAL_DRAW']=f'{target},1,2,3,4,5,6,9' # synthetic, test only
    m.main()
    with m.PATH.open() as f: a=list(csv.reader(f))
    assert len(a)==51 and a[1][0]==initial[2][0] and a[-1][0]==str(target)
    m.main()
    with m.PATH.open() as f: assert list(csv.reader(f))==a
    os.environ['MANUAL_DRAW']=f'{target},1,2,3,4,5,7,9'
    try: m.main();raise AssertionError('conflict should fail')
    except ValueError: pass
    with m.PATH.open() as f: assert list(csv.reader(f))==a
print('OK: rolling CSV update, eviction, idempotency, conflicts (synthetic fixture only)')
