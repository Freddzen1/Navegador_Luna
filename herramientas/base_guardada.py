#!/usr/bin/env python3
"""La base de datos que él ya tiene en el celular solo se abre si la app la reconoce.

Al compilar, Room escribe en app/schemas/ cómo es la base de cada versión. Este control falla si:
- las tablas cambiaron y la versión sigue con el mismo número (la app se cerraría al abrir), o
- falta guardar en el repo la versión nueva.
"""
import glob
import json
import os
import re
import subprocess
import sys

os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
git = lambda *a: subprocess.run(("git",) + a, capture_output=True, text=True).stdout
huella = lambda texto: json.loads(texto)["database"]["identityHash"]
malas = []

for f in sorted(glob.glob("app/schemas/*/*.json"), key=lambda p: int(os.path.basename(p)[:-5])):
    n, ahora = os.path.basename(f)[:-5], huella(open(f, encoding="utf-8").read())
    veces = git("log", "--format=%h", "--", f).split()
    if not veces:
        malas.append(f"La versión {n} de la base no está guardada: sube {f}, y no olvides su migración.")
    elif huella(git("show", f"{veces[-1]}:{f}")) != ahora:
        malas.append(f"Las tablas cambiaron y la base sigue en la versión {n}: súbele el número y escribe su migración.")

codigo = open("app/src/main/java/info/plateaukao/einkbro/database/BookmarkDao.kt", encoding="utf-8").read()
version = int(re.search(r"^\s+version = (\d+),", codigo, re.M)[1])
if not glob.glob(f"app/schemas/*/{version}.json"):
    malas.append(f"Room no escribió la versión {version} de la base.")
for v in range(1, version):
    if f"Migration({v}, {v + 1})" not in codigo or f".addMigrations(migration{v}To{v + 1})" not in codigo:
        malas.append(f"Falta la migración de la {v} a la {v + 1}.")

print("\n".join(malas) or f"La base está en la versión {version}, y las anteriores siguen iguales.")
sys.exit(bool(malas))
