package dev.kadr;

import dev.kadr.sources.*;

import java.util.*;

/** Answers like a Jellyfin server with one film and one series. */
final class MediaServerFake {
    static final Login LOGIN = new Login("anna", "topsecret");
    final List<String> reports = new ArrayList<>();
    long position;
    boolean played, silent;

    MediaServerFake(FileServer server) {
        server.handler = this::answer;
        server.files.put("/Videos/a1/stream", new byte[500]);
    }

    private FileServer.Answer answer(FileServer.Request request) {
        if (silent) return FileServer.Answer.text(503, "");
        return switch (request.path()) {
            case "/Users/AuthenticateByName" ->
                    request.body().contains("topsecret")
                            ? FileServer.Answer.text(200, "{\"User\":{\"Id\":\"u1\"},\"AccessToken\":\"token\"}")
                            : FileServer.Answer.text(401, "");
            case "/Users/u1/Views" ->
                    items("{\"Name\":\"Filme\",\"Id\":\"f\",\"IsFolder\":true,\"CollectionType\":\"movies\"}");
            case "/Users/u1/Items" -> items(film());
            case "/Users/u1/Items/a1" -> FileServer.Answer.text(200, film());
            case "/Users/u1/Items/a1/UserData" -> {
                reports.add(request.body());
                yield FileServer.Answer.text(200, "{}");
            }
            case "/Sessions/Logout" -> {
                reports.add("logout");
                yield FileServer.Answer.text(204, "");
            }
            default -> null;
        };
    }

    private static FileServer.Answer items(String item) {
        return FileServer.Answer.text(200, "{\"Items\":[" + item + "]}");
    }

    private String film() {
        return "{\"Name\":\"Glück\",\"Id\":\"a1\",\"Type\":\"Movie\",\"MediaType\":\"Video\",\"RunTimeTicks\":"
                + "36000000000,\"ProductionYear\":2020,\"ImageTags\":{\"Primary\":\"x\"},\"UserData\":{"
                + "\"PlaybackPositionTicks\":" + position * 10_000 + ",\"Played\":" + played + "},"
                + "\"MediaSources\":[{\"Id\":\"v1\",\"Container\":\"mkv\"}]}";
    }

    ServerDraft draft(FileServer server) {
        return new ServerDraft(ServerKind.JELLYFIN, "", server.root, LOGIN);
    }
}
