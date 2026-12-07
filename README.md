# MiniGit (Java)

A tiny Git-like version control system built from scratch in Java.

Instead of another CRUD app, this project implements the actual data structures behind Git:
a **SHA-256 content-addressable object store**, **Merkle trees**, a **commit DAG** and
**LCS-based diffs**. It is a DSA project you can demo in two minutes and explain for twenty.

[![Java CI](https://github.com/Sai2-max/minigit-java/actions/workflows/build.yml/badge.svg)](https://github.com/Sai2-max/minigit-java/actions/workflows/build.yml)

## Features

- `init`, `hash-object`, `cat-file`, `write-tree`, `ls-tree`
- `commit`, `log`, `status`, `diff`
- `branch`, `checkout` with working-tree restore
- `config` for `user.name` and `user.email`
- SHA-256 object ids with zlib-compressed storage
- Snapshot commits (no staging area: a commit records the whole working tree)
- Binary-safe blobs and line-by-line text diffs
- 13 unit and integration tests

## DSA concepts used

| Feature | Data structure / algorithm |
|---|---|
| Content-addressable storage | Hash table keyed by SHA-256 |
| Directory snapshots | Merkle tree with recursive traversal |
| History | Directed acyclic graph (commit DAG, DFS traversal) |
| `diff` | Longest common subsequence, O(n x m) dynamic programming |
| `status` | Tree flattening + map comparison |
| `checkout` | Map diff + recursive file restore |
| Object lookup | Sharded paths from the object hash |

## Requirements

- Java 17 or newer
- Maven 3.9+

## Build

```bash
mvn clean package
```

The runnable jar is written to `target/minigit.jar`.

## Quick start

```bash
mkdir demo
cd demo

java -jar ../target/minigit.jar init
java -jar ../target/minigit.jar config user.name "Your Name"
java -jar ../target/minigit.jar config user.email "you@example.com"

echo "hello MiniGit" > hello.txt
java -jar ../target/minigit.jar commit -m "first commit"

java -jar ../target/minigit.jar log
java -jar ../target/minigit.jar status
```

MiniGit has no index, so `commit` automatically snapshots the current working tree. That is a
deliberate simplification; see the roadmap below.

### Inspect the object database

```bash
java -jar ../target/minigit.jar hash-object -w hello.txt
java -jar ../target/minigit.jar write-tree
java -jar ../target/minigit.jar ls-tree -r <tree-hash>
java -jar ../target/minigit.jar cat-file -p <object-hash>
java -jar ../target/minigit.jar cat-file -t <object-hash>
```

### Diff two blobs

```bash
java -jar ../target/minigit.jar hash-object -w hello.txt > /tmp/old-hash
echo "hello changed" > hello.txt
java -jar ../target/minigit.jar hash-object -w hello.txt > /tmp/new-hash
java -jar ../target/minigit.jar diff $(cat /tmp/old-hash) $(cat /tmp/new-hash)
```

### Branch and checkout

```bash
java -jar ../target/minigit.jar branch feature
java -jar ../target/minigit.jar checkout feature
echo "feature work" > hello.txt
java -jar ../target/minigit.jar commit -m "feature commit"

java -jar ../target/minigit.jar checkout main
java -jar ../target/minigit.jar branch
```

## Commands

| Command | Description |
|---|---|
| `init [<dir>]` | Create a `.minigit` repository |
| `hash-object [-w] <file>` | Hash a blob (and store it with `-w`) |
| `cat-file -t\|-p <object>` | Show an object's type or content |
| `ls-tree [-r] <tree>` | List tree entries |
| `write-tree` | Snapshot the working tree and print the root tree hash |
| `commit -m <message>` | Snapshot the working tree and create a commit |
| `log [--oneline]` | Traverse the commit DAG |
| `status` | Compare the working tree with `HEAD` |
| `diff <blob> <blob>` | LCS line diff between two blobs |
| `branch [<name>]` | List branches or create one at `HEAD` |
| `checkout <branch>` | Switch branches and restore files |
| `config [<key>] [<value>]` | Read or write `user.name` / `user.email` |

## How it works

### Objects

Every object is stored under `.minigit/objects/` as:

```text
<type> <size>\0<content>
```

The bytes are compressed with zlib, and the file name is the SHA-256 of the uncompressed
header plus content. Identical content therefore reuses the same object.

### Trees

A tree object is a sorted list of entries:

```text
100644 blob <sha256>	hello.txt
40000  tree <sha256>	src
```

Because a tree hash depends on the hashes of its children, any file change changes every
hash up to the root: this is a Merkle tree. Empty directories and the `.minigit`, `.git` and
`target` folders are not snapshotted.

### Commits

A commit is a small text object pointing at a tree and zero or more parents:

```text
tree <sha256>
parent <sha256>
author Your Name <you@example.com> 1770000000

commit message
```

`HEAD` points at a branch ref (`.minigit/refs/heads/main`), and branches are just files
containing a commit hash. History is a DAG; `log` walks it with DFS and sorts by timestamp.

### Diff

`diff` reads two blobs, builds an LCS table, and walks it to emit `-`/`+`/space-prefixed
lines. Binary files (NUL bytes in the first 8 KB) are reported instead of diffed. To keep the
demo fast, each side is capped at 2,000 lines.

## Project layout

```text
src/main/java/com/minigit/
├── Main.java
├── MinigitException.java
├── cli/Cli.java              command parsing and output
└── core/
    ├── ObjectStore.java      SHA-256 + zlib object database
    ├── ObjectType.java
    ├── Tree.java             tree serialization
    ├── TreeEntry.java
    ├── TreeBuilder.java      working directory -> Merkle tree
    ├── Commit.java           commit model
    ├── Repository.java       .minigit layout, HEAD, refs, config
    ├── Workspace.java        flatten, compare, restore files
    └── Diff.java             LCS line diff
```

## Tests

```bash
mvn test
```

The suite covers object hashing/storage, deterministic tree snapshots, diff output, commit
graphs, branches and checkout restore.

## Limitations and roadmap

MiniGit is intentionally small. Ideas for extending it:

- Add a staging area (`index`) and `add` command
- Three-way merge and conflict resolution
- Packfiles and delta compression
- `.gitignore` support
- Tree diff (`diff <commit> <commit>`)
- Commit signing and timestamps per author

## License

MIT. See [LICENSE](LICENSE).
