package io.github.shaonialife.carptocar.zeeho;

/** Single-touch state machine; every accepted DOWN eventually emits UP, including on page exit. */
public final class PhoneGestureRouter {
    public enum Action { DOWN, MOVE, UP, CANCEL }
    public interface Receiver { boolean send(int x, int y, boolean down); }
    public interface Mapper { PhoneTouchMapper.Point map(float x, float y); }

    private final Receiver receiver;
    private PhoneTouchMapper.Point last;
    private boolean pressed;

    public PhoneGestureRouter(Receiver receiver) { this.receiver = receiver; }

    public void event(Action action, float x, float y, Mapper mapper) {
        PhoneTouchMapper.Point mapped = mapper.map(x, y);
        switch (action) {
            case DOWN:
                cancel();
                if (mapped != null && receiver.send(mapped.x, mapped.y, true)) {
                    pressed = true; last = mapped;
                }
                break;
            case MOVE:
                if (pressed && mapped != null) {
                    receiver.send(mapped.x, mapped.y, true); last = mapped;
                }
                break;
            case UP:
            case CANCEL:
                cancel();
                break;
        }
    }

    public void cancel() {
        if (pressed && last != null) receiver.send(last.x, last.y, false);
        pressed = false; last = null;
    }
}
