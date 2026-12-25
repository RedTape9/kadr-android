package dev.kadr.sources;

import dev.kadr.iptv.Task;

/**
 * What a media server says about itself.
 *
 * @param id stays the same when the device gets another address, or is empty
 * @param type of the service that lists folders
 * @param control address of that service
 */
public record DlnaDevice(String name, String id, String type, String control) {
    private static final String CONTENT = "urn:schemas-upnp-org:service:ContentDirectory:";

    public static DlnaDevice describe(Web web, String address, Task task) throws SourceException {
        UpnpDevice device = UpnpDevice.describe(web, address, task);
        String type = device.type(CONTENT);
        return new DlnaDevice(device.name(), device.id(), type, device.services().get(type));
    }
}
