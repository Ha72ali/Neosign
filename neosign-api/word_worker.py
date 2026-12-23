"""Single input, single PDF. Run only via the constrained NeoSign worker launcher."""
import io
import pathlib
import re
import struct
import subprocess
import sys
import zipfile
import olefile
from defusedxml import ElementTree as XML

def require(ok, status=20):
    if not ok:
        sys.exit(status)

def docx(data):
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        require(len(z.infolist()) <= 1500, 23)
        total = 0
        names = set()
        main = False
        body = False
        for entry in z.infolist():
            raw = entry.filename
            name = raw.lower()
            require(not entry.flag_bits & 1, 21)
            require(name not in names and not name.startswith('/') and '\\' not in name
                    and '..' not in name.split('/') and ':' not in name)
            names.add(name)
            total += entry.file_size
            require(total <= 48*1024**2 and entry.file_size <= 16*1024**2
                    and entry.file_size <= max(1024**2, entry.compress_size*150), 23)
            require(not re.search('vba|activex|embeddings/|customui/|externallinks/|\\.bin$', name), 22)
            content = z.read(entry)
            if not name.endswith(('.xml','.rels')):
                require(entry.is_dir() or name.endswith(('.png','.jpg','.jpeg','.gif','.bmp','.tif','.tiff','.emf','.wmf','.odttf')),22)
                continue
            root = XML.fromstring(content, forbid_dtd=True)
            if name == 'word/document.xml':
                body = root.tag.endswith('}document') and root.find('{*}body') is not None
            for node in root.iter():
                tag = node.tag.split('}')[-1]
                require(tag not in ('altChunk','object','oleObject','OLEObject','attachedTemplate','subDoc','control'),22)
                if tag == 'Override' and node.get('PartName') == '/word/document.xml':
                    main = node.get('ContentType') == 'application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml'
                if tag == 'Relationship':
                    target = node.get('Target','')
                    require(node.get('TargetMode','Internal') == 'Internal' and ':' not in target
                            and not target.startswith('//') and '\\' not in target,22)
                for key,value in node.attrib.items():
                    if key.split('}')[-1].lower() in ('href','src'):
                        require(value.startswith('#'),22)
                    require('macroenabled' not in value.lower(),22)
            require(not re.search(r'\b(DDE[AUTO]*|INCLUDEPICTURE|INCLUDETEXT|LINK|DATABASE)\b',
                    ''.join(n.text or '' for n in root.iter() if n.tag.endswith('}instrText')),re.I),22)
        require(main and body and '_rels/.rels' in names)

def doc(data):
    with olefile.OleFileIO(io.BytesIO(data), raise_defects=olefile.DEFECT_INCORRECT) as o:
        names = o.listdir(streams=True, storages=True)
        require(len(names) <= 256,23)
        require(not any(p[-1].lower() in ('encryptioninfo','encryptedpackage') for p in names),21)
        for parts in names:
            require(len(parts)==1 and parts[0].lower() in ('worddocument','0table','1table','data',
                    '\x05summaryinformation','\x05documentsummaryinformation','\x01compobj','\x01ole'),22)
        w = o.openstream('WordDocument').read()
        require(w[:2] == b'\xec\xa5' and len(w)>32)
        flags = struct.unpack_from('<H',w,10)[0]
        require(not flags & 0x8100,21)
        require(o.exists('1Table' if flags & 512 else '0Table'))
        for part in names:
            b = o.openstream(part).read().replace(b'\0',b'')
            require(not re.search(rb'INCLUDEPICTURE|INCLUDETEXT|DDEAUTO|HYPERLINK|https?://|file:|\\\\', b, re.I),22)

def main():
    data = sys.stdin.buffer.read(10*1024**2+1)
    require(0<len(data)<=10*1024**2,23)
    kind = sys.argv[1]
    require(kind in ('doc','docx'))
    if data.startswith(b'\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1'):
        doc(data)
        require(kind=='doc')
    else:
        require(kind=='docx' and data.startswith(b'PK\x03\x04'))
        docx(data)
    profile = pathlib.Path('/tmp/profile/user')
    profile.mkdir(parents=True)
    (profile/'registrymodifications.xcu').write_text('''<oor:items xmlns:oor="http://openoffice.org/2001/registry">
<item oor:path="/org.openoffice.Office.Common/Security/Scripting"><prop oor:name="MacroSecurityLevel" oor:op="fuse"><value>3</value></prop><prop oor:name="DisableMacrosExecution" oor:op="fuse"><value>true</value></prop></item>
<item oor:path="/org.openoffice.Office.Writer/Content/Update"><prop oor:name="Link" oor:op="fuse"><value>2</value></prop></item></oor:items>''')
    src = pathlib.Path('/tmp/input.'+kind)
    src.write_bytes(data)
    try:
        subprocess.run(['soffice','-env:UserInstallation=file:///tmp/profile','--headless','--norestore',
            '--nodefault','--nofirststartwizard','--convert-to','pdf:writer_pdf_Export','--outdir','/tmp',str(src)],
            stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=35,check=True)
    except subprocess.TimeoutExpired:
        sys.exit(24)
    pdf = pathlib.Path('/tmp/input.pdf')
    require(pdf.is_file())
    require(0<pdf.stat().st_size<=20*1024**2,23)
    sys.stdout.buffer.write(pdf.read_bytes())

try:
    main()
except Exception:
    sys.exit(20)
