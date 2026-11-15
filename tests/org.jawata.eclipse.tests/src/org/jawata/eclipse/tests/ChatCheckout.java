package org.jawata.eclipse.tests;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** The sibling checkout of jawata-chat that the tests take recorded sessions, the replay agent and the goldens from. */
final class ChatCheckout {

    private ChatCheckout() {
    }

    /**
     * The checkout: the folder JAWATA_CHAT names, else the jawata-chat next to this repository. It must be at the commit chat.ref names, the
     * one the bundled chat page is built from ({@link #atThePin}).
     */
    static Path root() {
        String named = System.getenv("JAWATA_CHAT");
        if (named != null && !named.isBlank()) {
            return atThePin(Path.of(named));
        }
        for (Path folder = Path.of("").toAbsolutePath(); folder != null; folder = folder.getParent()) {
            Path sibling = folder.resolveSibling("jawata-chat");
            if (Files.isDirectory(sibling)) {
                return atThePin(sibling);
            }
        }
        throw new AssertionError("jawata-chat is not next to jawata-eclipse and JAWATA_CHAT is not set");
    }

    /**
     * The checkout, refused when its HEAD is not the commit in chat.ref: its recorded sessions and goldens would then belong to another chat
     * than the page the bundle ships, and every comparison would fail or pass for that reason alone. Where no chat.ref or no git is found
     * the checkout is taken as it is, as before.
     */
    private static Path atThePin(Path checkout) {
        Path pinFile = null;
        for (Path folder = Path.of("").toAbsolutePath(); folder != null && pinFile == null; folder = folder.getParent()) {
            if (Files.isRegularFile(folder.resolve("chat.ref"))) {
                pinFile = folder.resolve("chat.ref");
            }
        }
        if (pinFile == null) {
            return checkout;
        }
        try {
            String pin = Files.readString(pinFile).strip();
            Process git = new ProcessBuilder("git", "-C", checkout.toString(), "rev-parse", "HEAD").redirectErrorStream(true).start();
            String head = new String(git.getInputStream().readAllBytes()).strip();
            if (git.waitFor() == 0 && !head.equals(pin)) {
                throw new AssertionError("the jawata-chat checkout at " + checkout + " is at " + head + " but " + pinFile + " names " + pin
                    + ": the bundled chat page is built from the pinned commit, so check that commit out there, or move chat.ref and rebuild the page"
                    + " (scripts/build-chat-page.sh)");
            }
        } catch (java.io.IOException unread) {
            return checkout;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        return checkout;
    }

    /** A recorded session of the contract package, such as R1. */
    static Path session(String name) {
        return root().resolve("packages/acp-contract/sessions/" + name + ".jsonl");
    }

    /** The command that starts the replay agent on a recorded session. */
    static List<String> replayCommand(String sessionName) {
        return List.of("node", root().resolve("packages/acp-contract/dist/bin/replay.js").toString(), session(sessionName).toString());
    }

    /** The view stream chat-core records for a session, which every host's chat must produce. */
    static Path golden(String sessionName) {
        return root().resolve("packages/chat-core/goldens/view-" + sessionName + ".json");
    }
}
