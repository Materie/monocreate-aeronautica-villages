"""Local MIT, AI-assisted Nov26: pinned bytecode edges, without class initialization."""
import re
import subprocess

def verify(classpath, edges):
    logs=[]
    for edge in edges:
        text=subprocess.run(['javap','-p','-c','-l','-classpath',classpath,edge['owner']],
                            check=True,capture_output=True,text=True).stdout
        start=text.index('  '+edge['method'])
        remainder=text[start+2:]
        boundary=re.search(r'(?m)^  \S',remainder)
        body=remainder[:boundary.start()] if boundary else remainder
        for marker,count in edge['markers'].items():
            actual=body.count(marker)
            if actual!=count:raise ValueError(f"Pinned edge changed: {edge['owner']} {edge['method']} {marker}: {actual} != {count}")
        for before,after in edge.get('order',[]):
            if body.index(before)>=body.index(after):raise ValueError('Pinned order changed')
        logs.append('PASS bytecode edges (not Mixin application): '+edge['owner']+' '+edge['method'])
    return logs
