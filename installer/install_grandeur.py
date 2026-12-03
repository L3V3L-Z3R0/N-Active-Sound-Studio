#!/usr/bin/env python3
"""Install the signed Grandeur release with Android Platform Tools on a computer."""
import argparse
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import shlex
import shutil
import subprocess
import sys
import tempfile
import time
import uuid
import zipfile
from datetime import datetime, timezone

HERE = Path(__file__).resolve().parent
PACKAGE = 'com.grandeur5w.activesound'
RECEIVER = PACKAGE + '/.PackVerificationReceiver'
APK_NAME = 'N-Active-Sound-Studio-0.11.0-Grandeur.apk'
LOCATIONS = {'upgrade': '/storage/upgrade/active-sound/packs'}
EXPECTED = {
 'ro.build.fingerprint': 'hyundai/wp_daudioplus_hyundai_kr/wp_daudioplus_hyundai_kr:4.4.2/KVT49L/eng.vmadmin.20260902.183132:user/dev-keys',
 'ro.product.name': 'wp_daudioplus_igpe21_kr',
 'ro.build.product': 'IGPE21.KOR.0000.V039.001.260902',
 'sys.product.partnumber': '96560G8JA0',
 'ro.build.version.incremental': 'eng.vmadmin.20260902.183132',
 'ro.build.version.release': '4.4.2', 'ro.hardware': 'tcc897x',
}


class Stop(RuntimeError): pass

def digest(path, limit=None):
 h=hashlib.sha256();remaining=limit
 with Path(path).open('rb') as f:
  while remaining is None or remaining:
   b=f.read(1024*1024 if remaining is None else min(1024*1024,remaining))
   if not b:break
   h.update(b)
   if remaining is not None:remaining-=len(b)
 if remaining not in (None,0):raise Stop('로컬 파일이 예상보다 짧습니다.')
 return h.hexdigest()

def write_json(path,obj):
 path=Path(path);path.parent.mkdir(parents=True,exist_ok=True)
 path.write_text(json.dumps(obj,ensure_ascii=False,indent=2)+'\n')

def free_bytes(output):
 rows=[x.split() for x in output.replace('\r','').splitlines() if x.strip()]
 if len(rows)<2:return None
 head=rows[0]
 for row in rows[1:]:
  if len(row)<4:continue
  token=row[3];m=re.fullmatch(r'(\d+(?:\.\d+)?)([KMGT]?)',token,re.I)
  if not m:continue
  n=float(m.group(1));unit=m.group(2).upper()
  if unit:return int(n*1024**('KMGT'.index(unit)+1))
  if any(x in head for x in ['1K-blocks','1024-blocks']):return int(n*1024)
 return None

def mount_rows(text):
 rows={}
 for line in text.replace('\r','').splitlines():
  cols=line.split()
  if len(cols)!=6:continue
  source,path,fs,options,_,_=cols
  if '\\' in source or '\\' in path:continue
  # Keep all entries. Unrelated mount stacks (e.g. /data/misc/dio) do not
  # determine the filesystem receiving this APK or sound pack.
  rows.setdefault(path,[]).append({'source':source,'path':path,'fs':fs,'options':options.split(','),'line':line})
 return rows

def unique_mount(rows,path):
 entries=rows.get(path,[])
 if len(entries)>1:raise Stop('설치에 사용하는 경로의 마운트가 중복되어 있습니다: '+path)
 return entries[0] if entries else None

def validate_mounts(text, location):
 if location not in LOCATIONS:raise Stop('허용되지 않은 저장소입니다.')
 rows=mount_rows(text);data=unique_mount(rows,'/data');root='/storage/'+location;m=unique_mount(rows,root)
 if not data or not m:raise Stop('현재 /data 및 선택 저장소의 정확한 마운트를 확인하지 못했습니다.')
 # A child mount on the actual pack path would bypass the verified root.
 target=LOCATIONS[location]
 for path in rows:
  if path!=root and (path==target or path.startswith(target+'/') or path.startswith(root+'/') and target.startswith(path+'/')):
   raise Stop('음원 저장 경로를 덮는 별도 마운트가 있습니다: '+path)
 if 'rw' not in m['options'] or 'ro' in m['options']:raise Stop('선택 저장소가 쓰기 가능한 마운트가 아닙니다.')
 if location=='upgrade':
  if m['source']!='/dev/block/platform/bdm/by-name/upgrade' or m['fs']!='ext4':raise Stop('확인된 upgrade 파티션과 다른 장치/파일시스템입니다.')
  proof=[m]
 else:raise Stop('허용되지 않은 저장소입니다.')
 if any(p['source']==data['source'] for p in proof):raise Stop('음원 저장소가 /data와 같은 장치입니다.')
 return {'location':location,'root':root,'dataSource':data['source'],'mounts':proof,
         'unrelatedDuplicatePaths':sorted(path for path,entries in rows.items() if len(entries)>1)}

def same_mount(a,b):
 fields=lambda x:[(r['source'],r['path'],r['fs'],tuple(r['options'])) for r in x['mounts']]
 return a['dataSource']==b['dataSource'] and fields(a)==fields(b)

def validate_receipt(row,operation,location,token,uid,pack):
 if not isinstance(row,dict):raise Stop('앱 검증 영수증이 JSON 객체가 아닙니다.')
 for key,value in [('operation',operation),('location',location),('token',token),('package',PACKAGE),('uid',uid)]:
  if row.get(key)!=value:raise Stop('앱 검증 영수증의 '+key+'가 현재 요청과 다릅니다.')
 if row.get('success') is not True or row.get('status')!='ok':raise Stop('앱 UID 검증 실패: '+str(row.get('error',row.get('status','알 수 없는 응답'))))
 if row.get('canonicalRoot')!=LOCATIONS[location]:raise Stop('앱이 확인한 저장 경로가 허용 경로와 다릅니다.')
 if row.get('schemaVersion')!=1 or row.get('packId')!=pack['packId'] or row.get('packFile')!=pack['fileName']:raise Stop('현재 APK 음원팩 계약과 다른 영수증입니다.')
 if operation=='probe':
  if row.get('sentinelRead') is not True:raise Stop('설치한 앱 UID의 실제 파일 읽기 성공을 확인하지 못했습니다.')
  for k in ['availableBytes','totalBytes']:
   if not isinstance(row.get(k),int) or isinstance(row[k],bool) or row[k]<0:raise Stop('앱 UID의 저장 공간 수치를 확인하지 못했습니다.')
 else:
  if row.get('verified') is not True or row.get('catalogReady') is not True or row.get('canonicalPath')!=LOCATIONS[location]+'/'+pack['fileName']:raise Stop('전체 음원팩 검증을 확인하지 못했습니다.')
  for k in ['sha256','bytes','entryCount']:
   if row.get(k)!=pack[k]:raise Stop('앱 검증 영수증의 음원팩 '+k+'가 다릅니다.')
  if row.get('packId')!=pack['packId']:raise Stop('검증된 음원팩 ID가 다릅니다.')
 return row

class Bridge:
 def __init__(self,adb,audit):self.adb=str(adb);self.serial=None;self.audit=Path(audit);self.calls=[]
 def run(self,args,timeout=30,allow_failure=False):
  cmd=[self.adb]+(['-s',self.serial] if self.serial else [])+list(args);start=time.monotonic()
  try:
   p=subprocess.run(cmd,capture_output=True,text=True,timeout=timeout)
   out=p.stdout.replace('\r','').strip();err=p.stderr.replace('\r','').strip()
   self.calls.append({'timeUTC':datetime.now(timezone.utc).isoformat(),'args':cmd[1:],'returncode':p.returncode,'elapsedSeconds':round(time.monotonic()-start,3),'stdout':out,'stderr':err});write_json(self.audit/'commands.json',self.calls)
   if p.returncode and not allow_failure:raise Stop(err or out or 'ADB 명령 실패')
   return p.returncode,out,err
  except subprocess.TimeoutExpired:
   self.calls.append({'timeUTC':datetime.now(timezone.utc).isoformat(),'args':cmd[1:],'timeout':timeout});write_json(self.audit/'commands.json',self.calls);raise Stop('ADB 작업 시간이 초과되었습니다. 부분 전송은 다음 실행 때 다시 전송합니다.')
 def shell(self,args,**kw):return self.run(['shell',shlex.join(list(args))],**kw)[1]
 def script(self,script,**kw):return self.shell(['sh','-c',script],**kw)
 def push(self,local,remote,timeout=1800):return self.run(['push',str(local),remote],timeout=timeout)[1]

def identify(b):
 _,out,_=b.run(['devices']);devices=[x.split()[0] for x in out.splitlines()[1:] if len(x.split())==2 and x.split()[1]=='device']
 if len(devices)!=1:raise Stop('ADB에 정상 연결된 차량이 정확히 한 대여야 합니다.')
 b.serial=devices[0]
 properties={k:b.shell(['getprop',k]) for k in EXPECTED}
 if properties!=EXPECTED:raise Stop('기존에 확인한 V039 헤드유닛과 다릅니다. 설치하지 않습니다.')
 boot=b.shell(['cat','/proc/sys/kernel/random/boot_id'])
 if not re.fullmatch('[a-f0-9-]{36}',boot):raise Stop('현재 부팅 ID를 확인하지 못했습니다.')
 return {'serial':b.serial,'properties':properties,'bootId':boot}

def guard_current(b,context,mount,location):
 if b.shell(['cat','/proc/sys/kernel/random/boot_id'])!=context['bootId']:raise Stop('작업 중 차량이 재부팅됐습니다. 다시 확인 후 재실행하세요.')
 current=validate_mounts(b.shell(['cat','/proc/mounts']),location)
 if not same_mount(current,mount):raise Stop('작업 중 저장소의 마운트가 변경됐습니다.')
 return current

def path_state(b,path):
 q=shlex.quote(path);out=b.script('if [ -L '+q+' ]; then echo SYMLINK; elif [ -f '+q+' ]; then echo FILE; elif [ -e '+q+' ]; then echo OTHER; else echo ABSENT; fi')
 if out not in ['SYMLINK','FILE','OTHER','ABSENT']:raise Stop('원격 파일 형식을 확인하지 못했습니다.')
 return out

def make_owned_directory(b,location):
 path=PurePosixPath(LOCATIONS[location]);commands=['umask 022']
 for d in [str(path.parent),str(path)]:
  q=shlex.quote(d)
  commands.append('if [ -L '+q+' ]; then exit 41; fi')
  commands.append('if [ ! -e '+q+' ]; then mkdir '+q+' || exit 42; chmod 0755 '+q+' || exit 43; fi')
  commands.append('[ -d '+q+' ] && [ -w '+q+' ] || exit 44')
 commands.append('echo ASD_DIRECTORY_OK')
 if b.script('; '.join(commands))!='ASD_DIRECTORY_OK':raise Stop('앱 전용 팩 디렉터리를 준비하지 못했습니다.')

def app_request(b,operation,location,uid,pack,audit,token=None):
 token=token or uuid.uuid4().hex
 out=b.shell(['am','broadcast','--user','0','-a',PACKAGE+'.VERIFY_SOUND_PACK','-n',RECEIVER,'--es','operation',operation,'--es','location',location,'--es','token',token],timeout=30)
 ack=re.search(r'\bresult=(-?\d+)\b',out)
 if any(x in out for x in ['Exception','Permission Denial','Error:','REJECTED']) or not re.search(r'\bENQUEUED\b',out) or (ack and int(ack.group(1))!=-1):raise Stop('보호된 앱 검증 요청이 수락되지 않았습니다: '+out)
 receipt='/sdcard/Android/data/'+PACKAGE+'/files/pack-verification/'+token+'.json';deadline=time.monotonic()+(120 if operation=='probe' else 1200);next_notice=time.monotonic()+15
 while time.monotonic()<deadline:
  code,raw,_=b.run(['shell',shlex.join(['cat',receipt])],timeout=20,allow_failure=True)
  found=None
  if code==0:
   try:found=json.loads(raw)
   except ValueError:pass
  if found is None:
   _,logs,_=b.run(['logcat','-d','-v','raw','-s','ASD_PACK_VERIFY:I','*:S'],timeout=20,allow_failure=True)
   for line in reversed(logs.splitlines()):
    start=line.find('{')
    if start>=0:
     try:r=json.loads(line[start:])
     except ValueError:continue
     if r.get('token')==token:found=r;break
  if found is not None:
   write_json(Path(audit)/(operation+'-'+token+'.json'),found)
   return validate_receipt(found,operation,location,token,uid,pack)
  if time.monotonic()>=next_notice:print('앱 UID에서 '+('음원팩 전체 해시·목록' if operation=='verify' else '파일 접근')+' 확인 중…',flush=True);next_notice=time.monotonic()+15
  time.sleep(.5)
 raise Stop('앱 검증 결과가 시간 안에 도착하지 않았습니다. 자동 재생하지 않았습니다.')

def ensure_space(free,needed,message):
 if free is None:raise Stop('현재 여유 공간을 해석하지 못했습니다. '+message)
 if free<needed:raise Stop(message+f' 필요 {needed/1024**3:.2f}GiB, 확인 {free/1024**3:.2f}GiB.')

def der_parts(raw):
    pos = 0
    while pos < len(raw):
        start = pos
        if pos + 2 > len(raw):
            raise Stop("Malformed APK signing data")
        tag, length = raw[pos], raw[pos + 1]
        pos += 2
        if length & 128:
            width = length & 127
            if not 1 <= width <= 4 or pos + width > len(raw):
                raise Stop("Malformed APK signing length")
            length = int.from_bytes(raw[pos:pos + width], "big")
            pos += width
        end = pos + length
        if end > len(raw):
            raise Stop("Truncated APK signing data")
        yield tag, raw[pos:end], raw[start:end]
        pos = end


def signing_certificate(apk):
    # This kit uses a single, self-signed certificate. Android Package Manager
    # independently verifies the complete v1 signature on installation.
    with zipfile.ZipFile(apk) as folder:
        signatures = [n for n in folder.namelist() if re.fullmatch(r"META-INF/[^/]+\.(RSA|DSA|EC)", n, re.I)]
        if len(signatures) != 1 or folder.getinfo(signatures[0]).file_size > 512 * 1024:
            raise Stop("APK가 단일 인증서로 서명된 형식인지 확인할 수 없습니다.")
        block = folder.read(signatures[0])
    try:
        outer, = der_parts(block)
        oid, wrapper = der_parts(outer[1])
        seq, = der_parts(wrapper[1])
        children = list(der_parts(seq[1]))
        certs = children[3]
        cert, = der_parts(certs[1])
        if (outer[0],oid[0],wrapper[0],seq[0],certs[0],cert[0]) != (48,6,160,48,160,48):
            raise ValueError()
        if oid[1].hex() != "2a864886f70d010702":
            raise ValueError()
        return hashlib.sha256(cert[2]).hexdigest()
    except (IndexError, ValueError):
        raise Stop("APK의 서명 인증서를 읽을 수 없습니다.")


def release_files(folder):
    apk = folder / APK_NAME
    manifest = {}
    for line in (folder / "SHA256SUMS").read_text(encoding="utf-8-sig").splitlines():
        checksum, sep, name = line.partition("  ")
        if not sep or not re.fullmatch("[a-f0-9]{64}", checksum) or name in manifest:
            raise Stop("SHA256SUMS 형식 오류")
        if not name or "\\" in name or ":" in name or any(v in ("", ".", "..") for v in name.split("/")):
            raise Stop("SHA256SUMS 경로 오류")
        file = folder / name
        if file.is_symlink() or not file.resolve().is_relative_to(folder.resolve()) or digest(file) != checksum:
            raise Stop("파일 SHA-256이 일치하지 않습니다: " + name)
        manifest[name] = checksum
    if APK_NAME not in manifest or signing_certificate(apk) != RELEASE_CERT:
        raise Stop("공개 배포 APK의 서명을 확인할 수 없습니다.")
    with zipfile.ZipFile(apk) as store:
        packs = [json.loads(store.read("assets/library/" + n)) for n in ("sound-pack.json", "studio-assets.json")]
        dex_bytes = store.getinfo("classes.dex").file_size
    for desc, pattern in zip(packs, (r"studio-[a-zA-Z0-9-]+\.aspack", r"studio-assets-[0-9a-f]{16}\.zip")):
        name = desc["fileName"]
        if desc.get("schemaVersion") != 1 or not re.fullmatch(pattern, name) or desc["entryCount"] <= 0:
            raise Stop("APK 팩 파일명 또는 설명서가 잘못되었습니다.")
        if manifest.get("packs/" + name) != desc["sha256"] or (folder / "packs" / name).stat().st_size != desc["bytes"]:
            raise Stop("APK에 선언된 팩과 배포 파일이 다릅니다: " + name)
    return apk, packs, dex_bytes


def installed(b, apk, work):
    path = b.shell(["pm","list","packages","-f",PACKAGE])
    exact = [line for line in path.splitlines() if line.endswith("=" + PACKAGE)]
    if not exact:
        # Avoid interpreting a broken package manager as an empty package list.
        if any(not line.startswith("package:") for line in path.splitlines()) or not re.search(
                r"(?m)^package:android$", b.shell(["pm", "list", "packages", "android"])):
            raise Stop("패키지 관리자에서 기존 설치 상태를 조회하지 못했습니다.")
        return False, False
    if len(exact) != 1 or not re.fullmatch(r"package:/data/app/com\.grandeur5w\.activesound-\d+\.apk=" + re.escape(PACKAGE), exact[0]):
        raise Stop("수동 관리가 필요한 기존 APK 설치 경로입니다.")
    code = re.search(r"\bversionCode=(\d+)\b", b.shell(["dumpsys", "package", PACKAGE]))
    if not code or int(code.group(1)) > 62:
        raise Stop("설치된 버전의 다운그레이드를 진행할 수 없습니다.")
    old = work / "installed.apk"
    b.run(["pull",exact[0][len("package:"):].split("=")[0],str(old)],timeout=90)
    if signing_certificate(old) != RELEASE_CERT:
        raise Stop("기존 앱과 공개판의 서명 인증서가 다릅니다. 기존 앱과 설정을 유지합니다. 기존 개발판은 같은 서명 키의 업데이트가 필요합니다.")
    return True, digest(old) == digest(apk)


def do_install(b, folder, apk, packs, dex_bytes, audit):
    location = "upgrade"
    context = identify(b)
    if b.shell(["getprop", "ro.build.version.sdk"]) != "19":
        raise Stop("Android API 19가 아닙니다.")
    mount = validate_mounts(b.shell(["cat", "/proc/mounts"]), location)
    root = LOCATIONS[location]
    with tempfile.TemporaryDirectory(dir=audit) as tmp:
        work = Path(tmp)
        has_app, identical = installed(b, apk, work)
        states = [path_state(b, root + "/" + p["fileName"]) for p in packs]
        if any(s not in ("FILE", "ABSENT") for s in states):
            raise Stop("기존 팩 경로를 확인하지 못했습니다.")
        missing = sum(p["bytes"] for p,s in zip(packs, states) if s == "ABSENT")
        if missing:
            ensure_space(free_bytes(b.shell(["df", "/storage/upgrade"])), 2 * 1024**3 + missing,
                         "두 팩을 설치하고 업데이트용 2GiB를 남기기에 공간이 부족합니다.")
        # New files are read back before publication; no second 2GB temporary PC file
        # is needed when an existing audio pack can be verified by the app itself.
        readback_bytes = max([p["bytes"] for i,(p,s) in enumerate(zip(packs, states)) if s == "ABSENT" or i==1] or [0])
        if shutil.disk_usage(work).free < readback_bytes + 16 * 1024**2:
            raise Stop("PC 설치 기록 폴더에 전송 파일 재검증용 여유 공간이 부족합니다.")
        guard_current(b, context, mount, location)
        if not identical:
            storage = b.shell(["dumpsys","devicestoragemonitor"])
            floor = storage_floor(storage)
            ensure_space(free_bytes(b.shell(["df", "/data"])), floor + apk.stat().st_size * 2 + 2 * dex_bytes + 1024**2,
                         "/data에 APK와 최적화 파일을 설치할 공간이 부족합니다.")
            args = ["install"] + (["-r"] if has_app else []) + [str(apk)]
            code, stdout, stderr = b.run(args, timeout=300, allow_failure=True)
            if code or stdout.splitlines().count("Success") != 1:
                raise Stop("Android 설치 실패: " + (stderr or stdout))
            if not installed(b, apk, work)[1]:
                raise Stop("설치된 APK의 해시가 배포본과 다릅니다.")
        package_info = b.shell(["dumpsys", "package", PACKAGE])
        uid = re.search(r"\buserId=(\d+)\b", package_info)
        if not uid or int(uid.group(1)) < 10000 or not re.search(r"\bversionCode=62\b", package_info):
            raise Stop("설치된 앱의 버전 또는 UID가 다릅니다.")
        guard_current(b, context, mount, location)
        make_owned_directory(b, location)
        for i,desc in enumerate(packs):
            path = root + "/" + desc["fileName"]
            state = path_state(b, path)
            back = work / "readback"
            if state == "FILE":
                if i == 1:  # The application checks the entire audio pack below.
                    check_remote(b, path, back, desc)
                continue
            if state != "ABSENT":
                raise Stop("기존 팩 경로가 일반 파일이 아닙니다.")
            stage = root + "/.asd-stage-" + uuid.uuid4().hex
            if b.script("mkdir " + shlex.quote(stage) + " && echo READY") != "READY":
                raise Stop("새 임시 경로를 준비하지 못했습니다.")
            staged = stage + "/pack"
            try:
                guard_current(b, context, mount, location)
                ensure_space(free_bytes(b.shell(["df", "/storage/upgrade"])), desc["bytes"] + 2 * 1024**3, "음원팩 여유 공간 부족")
                b.push(folder / "packs" / desc["fileName"], staged, timeout=1800)
                check_remote(b, staged, back, desc)
                guard_current(b, context, mount, location)
                command = "chmod 0644 " + shlex.quote(staged) + " && ln " + shlex.quote(staged) + " " + shlex.quote(path)
                if b.script(command + " && echo ADDED") != "ADDED":
                    if path_state(b,path) != "FILE":
                        raise Stop("전송한 팩을 최종 경로에 등록하지 못했습니다.")
                    check_remote(b, path, back, desc)
            finally:
                guard_current(b,context,mount,location)
                b.shell(["rm","-f",staged])
                b.shell(["rmdir",stage])
        guard_current(b, context, mount, location)
        result = app_request(b,"verify",location,int(uid.group(1)),packs[0],audit)
        guard_current(b, context, mount, location)
        return result


def storage_floor(raw):
    rows = re.findall(r"\bmMemLowThreshold=(\d+(?:\.\d+)?)(KB|MB|GB|B)\b", raw)
    if len(rows) != 1:
        raise Stop("기기의 저용량 기준을 확인하지 못했습니다.")
    number, unit = rows[0]
    if float(number) <= 0:
        raise Stop("저용량 기준이 유효하지 않습니다.")
    return max(64 * 1024**2, int(float(number) * 1024**{"KB":1,"MB":2,"GB":3,"B":0}[unit]) + 65536)


def check_remote(b, path, local, desc):
    b.run(["pull",path,str(local)],timeout=1800)
    if local.stat().st_size != desc["bytes"] or digest(local) != desc["sha256"]:
        raise Stop("차량 파일을 다시 읽은 결과 원본과 다릅니다: " + path)
    local.unlink()


RELEASE_CERT = "35787a89c316a53904b83546363167593eafa37eed13b6063c5ad3e87eb10a64"


def main():
    parser = argparse.ArgumentParser(description="그랜저 IGPE V039용 N 액티브 사운드 스튜디오 설치")
    parser.add_argument("--adb", default="adb", help="Android SDK Platform-Tools의 adb 경로")
    parser.add_argument("--dry-run", action="store_true", help="PC의 배포 파일만 검증")
    args = parser.parse_args()
    apk, packs, dex_bytes = release_files(HERE)
    if args.dry_run:
        print("APK·오디오 및 화면 데이터팩을 확인했습니다. 기기 연결 없이 검증했습니다.")
        return
    adb = shutil.which(args.adb)
    if not adb:
        raise Stop("Android SDK Platform-Tools를 설치하고 --adb로 경로를 지정하세요.")
    stamp = datetime.now().strftime("%Y%m%d-%H%M%S") + "-" + uuid.uuid4().hex[:8]
    audit = Path(tempfile.gettempdir()) / ("n-ass-install-" + stamp)
    audit.mkdir()
    print("설치 기록:", audit, flush=True)
    receipt = do_install(Bridge(adb,audit), HERE, apk, packs, dex_bytes, audit)
    print("앱과 두 팩을 확인했습니다. 헤드유닛에서 N 액티브 사운드 스튜디오를 열 수 있습니다.")
    write_json(audit/"result.json",receipt)


if __name__ == "__main__":
    try:
        main()
    except (Stop,OSError,ValueError,KeyError,zipfile.BadZipFile,subprocess.SubprocessError) as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
