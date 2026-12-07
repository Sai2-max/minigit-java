package com.minigit.cli;

import com.minigit.MinigitException;
import com.minigit.core.Commit;
import com.minigit.core.Diff;
import com.minigit.core.ObjectStore;
import com.minigit.core.ObjectType;
import com.minigit.core.Repository;
import com.minigit.core.Tree;
import com.minigit.core.TreeBuilder;
import com.minigit.core.TreeEntry;
import com.minigit.core.Workspace;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Parses command line arguments and prints results. All real work happens in the core package.
 */
public final class Cli {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("EEE MMM d HH:mm:ss yyyy Z");

    private final PrintStream out;
    private final PrintStream err;

    public Cli(PrintStream out, PrintStream err) {
        this.out = out;
        this.err = err;
    }

    public int run(String[] args) {
        if (args.length == 0 || isHelp(args[0])) {
            printUsage();
            return 0;
        }

        String command = args[0];
        try {
            switch (command) {
                case "init" -> init(args);
                case "hash-object" -> hashObject(args);
                case "cat-file" -> catFile(args);
                case "ls-tree" -> lsTree(args);
                case "write-tree" -> writeTree(args);
                case "commit" -> commit(args);
                case "log" -> log(args);
                case "status" -> status(args);
                case "diff" -> diff(args);
                case "branch" -> branch(args);
                case "checkout" -> checkout(args);
                case "config" -> config(args);
                default -> {
                    err.println("minigit: unknown command '" + command + "'");
                    printUsage();
                    return 1;
                }
            }
            return 0;
        } catch (MinigitException e) {
            err.println("minigit: " + e.getMessage());
            return 1;
        } catch (RuntimeException e) {
            err.println("minigit: unexpected error: " + e.getMessage());
            return 1;
        }
    }

    private static boolean isHelp(String arg) {
        return arg.equals("help") || arg.equals("--help") || arg.equals("-h");
    }

    private void init(String[] args) {
        Path directory = args.length > 1 ? Path.of(args[1]) : Path.of(".");
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new MinigitException("could not create " + directory, e);
        }
        Repository repository = Repository.init(directory);
        out.println("Initialized empty MiniGit repository in " + repository.minigitDir());
    }

    private void hashObject(String[] args) {
        boolean write = false;
        String file = null;
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("-w")) {
                write = true;
            } else if (file == null) {
                file = args[i];
            } else {
                throw new MinigitException("usage: minigit hash-object [-w] <file>");
            }
        }
        if (file == null) {
            throw new MinigitException("usage: minigit hash-object [-w] <file>");
        }

        byte[] content = readFile(Path.of(file));
        if (!write) {
            out.println(ObjectStore.hashObject(ObjectType.BLOB, content));
            return;
        }
        Repository repository = openRepository();
        out.println(repository.objectStore().write(ObjectType.BLOB, content));
    }

    private void catFile(String[] args) {
        if (args.length != 3 || (!args[1].equals("-t") && !args[1].equals("-p"))) {
            throw new MinigitException("usage: minigit cat-file (-t | -p) <object>");
        }
        Repository repository = openRepository();
        ObjectStore.StoredObject object = repository.objectStore().read(args[2]);
        if (args[1].equals("-t")) {
            out.println(object.type().id());
        } else {
            out.write(object.content(), 0, object.content().length);
            out.flush();
        }
    }

    private void lsTree(String[] args) {
        boolean recursive = false;
        String hash = null;
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("-r")) {
                recursive = true;
            } else if (hash == null) {
                hash = args[i];
            } else {
                throw new MinigitException("usage: minigit ls-tree [-r] <tree>");
            }
        }
        if (hash == null) {
            throw new MinigitException("usage: minigit ls-tree [-r] <tree>");
        }
        printTree(openRepository().objectStore(), hash, "", recursive);
    }

    private void printTree(ObjectStore store, String treeHash, String prefix, boolean recursive) {
        ObjectStore.StoredObject object = store.read(treeHash);
        if (object.type() != ObjectType.TREE) {
            throw new MinigitException(treeHash + " is not a tree");
        }
        for (TreeEntry entry : Tree.parse(object.content())) {
            String path = prefix.isEmpty() ? entry.name() : prefix + "/" + entry.name();
            if (entry.type() == ObjectType.TREE && recursive) {
                printTree(store, entry.hash(), path, true);
            } else {
                out.println(entry.mode() + " " + entry.type().id() + " " + entry.hash() + "\t" + path);
            }
        }
    }

    private void writeTree(String[] args) {
        if (args.length != 1) {
            throw new MinigitException("usage: minigit write-tree");
        }
        Repository repository = openRepository();
        TreeBuilder.Snapshot snapshot =
                TreeBuilder.build(repository.workTree(), repository.objectStore(), true);
        out.println(snapshot.rootTree());
    }

    private void commit(String[] args) {
        String message = null;
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("-m") && i + 1 < args.length) {
                message = args[++i];
            } else {
                throw new MinigitException("usage: minigit commit -m <message>");
            }
        }
        if (message == null) {
            throw new MinigitException("usage: minigit commit -m <message>");
        }

        Repository repository = openRepository();
        TreeBuilder.Snapshot snapshot =
                TreeBuilder.build(repository.workTree(), repository.objectStore(), true);
        String parent = repository.headCommit();
        List<String> parents = parent == null ? List.of() : List.of(parent);
        Commit commit = new Commit(snapshot.rootTree(), parents, repository.author(),
                Instant.now().getEpochSecond(), message);
        String hash = repository.objectStore().write(ObjectType.COMMIT, commit.serialize());
        repository.updateCurrentBranch(hash);

        String firstLine = message.lines().findFirst().orElse("");
        out.println("[" + repository.currentBranch() + " " + shortHash(hash) + "] " + firstLine);
    }

    private void log(String[] args) {
        boolean oneline = false;
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("--oneline")) {
                oneline = true;
            } else {
                throw new MinigitException("usage: minigit log [--oneline]");
            }
        }

        Repository repository = openRepository();
        String head = repository.headCommit();
        if (head == null) {
            out.println("fatal: your current branch '" + repository.currentBranch()
                    + "' does not have any commits yet");
            return;
        }

        for (CommitInfo info : collectCommits(repository.objectStore(), head)) {
            if (oneline) {
                String firstLine = info.commit().message().lines().findFirst().orElse("");
                out.println(shortHash(info.hash()) + " " + firstLine);
            } else {
                out.println("commit " + info.hash());
                out.println("Author: " + info.commit().author());
                String date = DATE_FORMAT.format(
                        Instant.ofEpochSecond(info.commit().timestamp()).atZone(ZoneId.systemDefault()));
                out.println("Date:   " + date);
                out.println();
                for (String line : info.commit().message().split("\n", -1)) {
                    out.println("    " + line);
                }
                out.println();
            }
        }
    }

    private record CommitInfo(String hash, Commit commit) {
    }

    private List<CommitInfo> collectCommits(ObjectStore store, String head) {
        Map<String, CommitInfo> byHash = new HashMap<>();
        Deque<String> stack = new ArrayDeque<>();
        stack.push(head);
        while (!stack.isEmpty()) {
            String hash = stack.pop();
            if (byHash.containsKey(hash)) {
                continue;
            }
            Commit commit = Commit.read(store, hash);
            byHash.put(hash, new CommitInfo(hash, commit));
            for (String parent : commit.parents()) {
                stack.push(parent);
            }
        }
        List<CommitInfo> commits = new ArrayList<>(byHash.values());
        commits.sort(Comparator.comparingLong((CommitInfo info) -> info.commit().timestamp())
                .reversed()
                .thenComparing(CommitInfo::hash));
        return commits;
    }

    private void status(String[] args) {
        if (args.length != 1) {
            throw new MinigitException("usage: minigit status");
        }
        Repository repository = openRepository();
        String head = repository.headCommit();
        Map<String, String> headFiles = head == null
                ? Map.of()
                : Workspace.flatten(repository.objectStore(),
                        Commit.read(repository.objectStore(), head).tree());
        TreeBuilder.Snapshot snapshot =
                TreeBuilder.build(repository.workTree(), repository.objectStore(), false);
        Workspace.Status status = Workspace.compare(headFiles, snapshot.blobs());

        out.println("On branch " + repository.currentBranch());
        if (!status.added().isEmpty()) {
            out.println();
            out.println("Untracked files:");
            out.println("  (commit the working tree to record them)");
            for (String path : status.added()) {
                out.println("\t" + path);
            }
        }
        if (!status.modified().isEmpty() || !status.deleted().isEmpty()) {
            out.println();
            out.println("Changes not staged for commit:");
            for (String path : status.modified()) {
                out.println("\tmodified:   " + path);
            }
            for (String path : status.deleted()) {
                out.println("\tdeleted:    " + path);
            }
        }
        out.println();
        if (status.isClean()) {
            out.println("nothing to commit, working tree clean");
        } else {
            out.println("changes are not staged (MiniGit commits the whole working tree)");
        }
    }

    private void diff(String[] args) {
        if (args.length != 3) {
            throw new MinigitException("usage: minigit diff <blob> <blob>");
        }
        Repository repository = openRepository();
        ObjectStore store = repository.objectStore();
        ObjectStore.StoredObject oldObject = store.read(args[1]);
        ObjectStore.StoredObject newObject = store.read(args[2]);
        if (oldObject.type() != ObjectType.BLOB || newObject.type() != ObjectType.BLOB) {
            throw new MinigitException("diff currently supports blob objects only");
        }
        out.print(Diff.render(shortHash(args[1]), shortHash(args[2]),
                oldObject.content(), newObject.content()));
    }

    private void branch(String[] args) {
        Repository repository = openRepository();
        if (args.length == 1) {
            String current = repository.currentBranch();
            for (String branch : repository.branches()) {
                out.println((branch.equals(current) ? "* " : "  ") + branch);
            }
            return;
        }
        if (args.length != 2) {
            throw new MinigitException("usage: minigit branch [<name>]");
        }
        String name = args[1];
        if (repository.branchExists(name)) {
            throw new MinigitException("branch already exists: " + name);
        }
        String head = repository.headCommit();
        if (head == null) {
            throw new MinigitException("cannot create a branch before the first commit");
        }
        repository.writeRef(name, head);
        out.println("Created branch '" + name + "' at " + shortHash(head));
    }

    private void checkout(String[] args) {
        if (args.length != 2) {
            throw new MinigitException("usage: minigit checkout <branch>");
        }
        Repository repository = openRepository();
        String name = args[1];
        if (!repository.branchExists(name)) {
            throw new MinigitException("branch not found: " + name);
        }

        String targetHash = repository.readRef(name);
        Commit target = Commit.read(repository.objectStore(), targetHash);
        String head = repository.headCommit();
        Map<String, String> currentFiles = head == null
                ? Map.of()
                : Workspace.flatten(repository.objectStore(),
                        Commit.read(repository.objectStore(), head).tree());
        Map<String, String> targetFiles =
                Workspace.flatten(repository.objectStore(), target.tree());

        Workspace.restore(repository.workTree(), repository.objectStore(), currentFiles, targetFiles);
        repository.setHeadToBranch(name);
        out.println("Switched to branch '" + name + "'");
    }

    private void config(String[] args) {
        Repository repository = openRepository();
        if (args.length == 1) {
            out.println("user.name=" + repository.config("user.name"));
            out.println("user.email=" + repository.config("user.email"));
            return;
        }
        if (args.length == 2) {
            String value = repository.config(args[1]);
            if (value == null) {
                throw new MinigitException("unknown config key: " + args[1]);
            }
            out.println(value);
            return;
        }
        if (args.length == 3) {
            String key = args[1];
            if (!key.equals("user.name") && !key.equals("user.email")) {
                throw new MinigitException("unknown config key: " + key);
            }
            repository.setConfig(key, args[2]);
            return;
        }
        throw new MinigitException("usage: minigit config [<key>] [<value>]");
    }

    private Repository openRepository() {
        return Repository.open(Path.of("."));
    }

    private byte[] readFile(Path path) {
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new MinigitException("could not read " + path, e);
        }
    }

    private static String shortHash(String hash) {
        return hash.substring(0, 7);
    }

    private void printUsage() {
        out.println("""
                MiniGit - a tiny Git-like version control system

                Usage: minigit <command> [<args>]

                Commands:
                  init [<dir>]               Create a new repository
                  hash-object [-w] <file>    Hash a file (optionally store it)
                  cat-file -t|-p <object>    Show an object's type or content
                  ls-tree [-r] <tree>        List tree entries
                  write-tree                 Snapshot the working tree
                  commit -m <message>        Record a snapshot
                  log [--oneline]            Show commit history
                  status                     Compare working tree with HEAD
                  diff <blob> <blob>         Line diff between two blobs
                  branch [<name>]            List or create branches
                  checkout <branch>          Switch branches
                  config [<key>] [<value>]   Show or set configuration
                  help                       Show this help
                """);
    }
}
