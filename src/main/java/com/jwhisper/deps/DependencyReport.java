package com.jwhisper.deps;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class DependencyReport {
    private final List<DependencyIssue> issues = new CopyOnWriteArrayList<>();

    public void add(DependencyIssue issue) {
        issues.add(issue);
    }

    /** Clears the ffmpeg problem once the user has pointed the app at a working executable. */
    public void resolveFfmpeg() {
        issues.removeIf(issue -> issue.message().startsWith("ffmpeg"));
    }

    public List<DependencyIssue> issues() {
        return Collections.unmodifiableList(issues);
    }

    public boolean hasIssues() {
        return !issues.isEmpty();
    }

    public boolean canTranscribe() {
        return issues.stream().noneMatch(DependencyIssue::blocksTranscription);
    }

    public String firstUserMessage() {
        // One snapshot: resolveFfmpeg() can empty the list on another thread between the two reads.
        List<DependencyIssue> snapshot = List.copyOf(issues);
        if (snapshot.isEmpty()) {
            return "Ready.";
        }
        DependencyIssue issue = snapshot.get(0);
        if (issue.hint() == null || issue.hint().isBlank()) {
            return issue.message();
        }
        return issue.message() + "\n\n" + issue.hint();
    }
}
