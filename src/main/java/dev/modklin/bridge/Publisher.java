package dev.modklin.bridge;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

final class Publisher {
    interface Export { void write(Path pending) throws IOException; }

    static void json(Path dir, String file, Object value) throws IOException {
        try (Writer out = Files.newBufferedWriter(dir.resolve(file), StandardCharsets.UTF_8)) {
            Bridge.JSON.toJson(value, out);
        }
    }

    static boolean reuse(Path previous, Path file) throws IOException {
        if (!Files.isRegularFile(previous, LinkOption.NOFOLLOW_LINKS) || Files.size(previous) == 0) return false;
        Files.createDirectories(file.getParent());
        try {
            Files.createLink(file, previous);
        } catch (IOException | UnsupportedOperationException e) {
            try {
                Files.copy(previous, file);
            } catch (FileAlreadyExistsException collision) {
                throw collision;
            } catch (IOException failure) {
                Files.deleteIfExists(file);
                throw failure;
            }
        }
        return true;
    }

    static void publish(Path root, Export export) throws IOException {
        Files.createDirectories(root);
        Path pending = Files.createTempDirectory(root, "pending-");
        try {
            export.write(pending);
            commit(pending, false);
        } finally {
            cleanup(pending);
        }
    }

    static void commit(Path pending, boolean iconsOnly) throws IOException {
        Path root = pending.getParent();
        Path target = root.resolve("dump");
        Path backup = root.resolve("previous-" + UUID.randomUUID());
        try {
            if (Files.isSymbolicLink(target)) throw new IOException("Unexpected dump link");
            if (iconsOnly) {
                replaceFiles(pending, target, backup);
                return;
            }
            if (Files.exists(target)) {
                try {
                    move(target, backup);
                } catch (AccessDeniedException locked) {
                    replaceFiles(pending, target, backup);
                    return;
                }
            }
            try {
                move(pending, target);
            } catch (IOException failure) {
                if (Files.exists(backup)) move(backup, target);
                if (!(failure instanceof AccessDeniedException)) throw failure;
                Files.createDirectories(target);
                replaceFiles(pending, target, backup);
                return;
            }
            cleanup(backup);
        } finally {
            cleanup(pending);
        }
    }

    static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(from, to);
        }
    }

    // Hide the old manifest first. Readers must never see a manifest over mixed files.
    static void replaceFiles(Path pending, Path target, Path backup) throws IOException {
        Files.createDirectory(backup);
        List<String> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(pending)) {
            for (Path path : stream) files.add(path.getFileName().toString());
        }
        files.remove("manifest.json");
        files.add("manifest.json");
        List<String> saved = new ArrayList<>(), installed = new ArrayList<>();
        try {
            for (int i = files.size() - 1; i >= 0; i--) {
                String name = files.get(i);
                if (Files.exists(target.resolve(name))) {
                    move(target.resolve(name), backup.resolve(name));
                    saved.add(name);
                }
            }
            for (String name : files) {
                move(pending.resolve(name), target.resolve(name));
                installed.add(name);
            }
        } catch (IOException failure) {
            for (String name : installed) move(target.resolve(name), pending.resolve(name));
            Collections.reverse(saved);
            for (String name : saved) move(backup.resolve(name), target.resolve(name));
            throw failure;
        }
        cleanup(backup);
    }

    static void cleanup(Path dir) {
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path path : stream) {
                if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) cleanup(path);
                else Files.delete(path);
            }
        } catch (IOException ignored) { return; }
        try { Files.deleteIfExists(dir); } catch (IOException ignored) { /* locked or contains subfolders */ }
    }
}
