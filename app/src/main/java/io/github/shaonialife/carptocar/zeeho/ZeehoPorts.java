package io.github.shaonialife.carptocar.zeeho;

public final class ZeehoPorts {
    public static final ZeehoPorts DEFAULT = new ZeehoPorts(10922, 10711, 10710, 10930);
    public final int control, auxiliary, video, announcement;

    public ZeehoPorts(int control, int auxiliary, int video, int announcement) {
        this.control = checked(control);
        this.auxiliary = checked(auxiliary);
        this.video = checked(video);
        this.announcement = checked(announcement);
    }

    private static int checked(int port) {
        if (port < 1 || port > 65535) throw new IllegalArgumentException("invalid port");
        return port;
    }
}
