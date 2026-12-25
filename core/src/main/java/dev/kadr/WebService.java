package dev.kadr;

import java.io.IOException;
import java.util.Map;

/** Exchanges small texts with a web service. */
public interface WebService {
    /**
     * @param body null for none
     */
    record Request(String method, String address, Map<String, String> headers, String body) {
        /** Addresses and headers contain keys. */
        @Override
        public String toString() {
            return "Request";
        }
    }

    record Reply(int status, String body) {
        public boolean ok() {
            return status / 100 == 2;
        }
    }

    /** Also returns replies that report an error. */
    Reply send(Request request) throws IOException;
}
