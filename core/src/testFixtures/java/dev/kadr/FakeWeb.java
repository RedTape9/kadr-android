package dev.kadr;

import java.io.IOException;
import java.util.*;

/** Answers requests with prepared replies and remembers what was asked. */
public final class FakeWeb implements WebService {
    public final List<Request> requests = new ArrayList<>();
    private final Map<String, Reply> replies = new LinkedHashMap<>();
    public boolean offline;

    /**
     * @param part of the method and address, such as "GET https://host/path"
     */
    public FakeWeb on(String part, int status, String body) {
        replies.put(part, new Reply(status, body));
        return this;
    }

    @Override
    public synchronized Reply send(Request request) throws IOException {
        requests.add(request);
        if (offline) throw new IOException("offline");
        String line = request.method() + " " + request.address();
        Reply found = new Reply(404, "{}");
        int longest = 0;
        for (Map.Entry<String, Reply> each : replies.entrySet())
            if (line.contains(each.getKey()) && each.getKey().length() > longest) {
                longest = each.getKey().length();
                found = each.getValue();
            }
        return found;
    }

    public Request last() {
        return requests.get(requests.size() - 1);
    }
}
