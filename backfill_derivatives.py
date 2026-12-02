import subprocess, os
from PIL import Image, ImageOps

ROOT = '/root/lovezs/data/media'

def psql(q):
    return subprocess.run(
        ['docker', 'exec', 'lovezs-postgres', 'psql', '-U', 'lovezs', '-d', 'lovezs', '-t', '-A', '-F', '|', '-c', q],
        capture_output=True, text=True).stdout

rows = psql("SELECT id,filename FROM lovezs_photo WHERE compressed_url='' AND mimetype LIKE 'image/%' AND mimetype NOT LIKE '%heic%' AND mimetype NOT LIKE '%heif%';")
os.makedirs(os.path.join(ROOT, 'thumbnails'), exist_ok=True)
os.makedirs(os.path.join(ROOT, 'compressed'), exist_ok=True)
done = []
for line in rows.strip().splitlines():
    if not line.strip():
        continue
    pid, fn = line.split('|', 1)
    base = fn.rsplit('.', 1)[0]
    src = os.path.join(ROOT, fn)
    if not os.path.exists(src):
        continue
    try:
        im = ImageOps.exif_transpose(Image.open(src)).convert('RGB')
        t = im.copy(); t.thumbnail((960, 960))
        t.save(os.path.join(ROOT, 'thumbnails', base + '.webp'), 'WEBP', quality=85)
        d = im.copy(); d.thumbnail((1600, 1600))
        d.save(os.path.join(ROOT, 'compressed', base + '.webp'), 'WEBP', quality=85)
        psql("UPDATE lovezs_photo SET compressed_url='/media/compressed/%s.webp' WHERE id=%s;" % (base, pid))
        done.append(pid)
    except Exception as e:
        print('ERR', pid, repr(e))
print('BACKFILLED', done)