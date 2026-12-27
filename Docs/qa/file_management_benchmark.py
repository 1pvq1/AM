"""Compare the two Organize read paths and the duplicate-size index on synthetic data."""
import json
from pathlib import Path
import sqlite3
from statistics import median
from time import perf_counter


SHARED = Path(__file__).resolve().parents[2] / "AndroidMaiden/shared"
SCHEMAS = SHARED / "schemas/com.example.androidmaiden.data.local.AppDatabase"
DAO = (SHARED / "src/commonMain/kotlin/com/example/androidmaiden/data/local/FileMetadataDao.kt").read_text()


def query(method):
    return DAO.split("fun " + method + "(")[0].rsplit('@Query("""', 1)[1].split('"""')[0]


def fixture(count, version):
    db = sqlite3.connect(":memory:")
    for table in json.loads((SCHEMAS / f"{version}.json").read_text())["database"]["entities"]:
        name = table["tableName"]
        if name in ("file_metadata", "file_tag_xref"):
            for statement in [table, *table["indices"]]:
                db.execute(statement["createSql"].replace("${TABLE_NAME}", name))
    db.execute("""
        WITH RECURSIVE numbers(n) AS (VALUES(0) UNION ALL SELECT n+1 FROM numbers WHERE n+1 < ?)
        INSERT INTO file_metadata(path,name,isDirectory,lastModified,size,parentPath,metadataStatus,isFavorite,isTrash)
        SELECT '/v/'||(n%100)||'/file_'||n,'file_'||n,0,1,1+n%(? / 2),'/v/'||(n%100),0,0,0 FROM numbers
    """, (count, count))
    return db


def compare(databases, statements, params):
    elapsed = [[], []]
    for pair in range(6):
        for i in (0, 1) if pair % 2 == 0 else (1, 0):
            start = perf_counter()
            rows = list(databases[i].execute(statements[i], params))
            elapsed[i].append(1000 * (perf_counter() - start))
            if pair == 0 and i == 0:
                reference = rows
            assert rows == reference
    for db, statement, samples in zip(databases, statements, elapsed):
        plan = db.execute("EXPLAIN QUERY PLAN " + statement, params).fetchone()[3]
        print(plan, "median ms", round(median(samples[1:]), 3), "samples", [round(x, 3) for x in samples[1:]])


if __name__ == "__main__":
    print("SQLite", sqlite3.sqlite_version)
    for count in (1000, 10000, 100000):
        print(count)
        databases = [fixture(count, version) for version in (18, 19)]
        compare(databases, [query("observeOrganizePage"), query("folderPage")],
                dict(folder="/v/1", root=None, search="", untagged=0, includedCount=0,
                     include=None, exclude=None, limit=101, offset=0))
        compare(databases, [query("duplicateSizes")] * 2, dict(after=0))
        for db in databases:
            db.close()

