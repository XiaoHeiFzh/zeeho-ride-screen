import io.github.shaonialife.carptocar.zeeho.ZeehoSubscriptionSlot;

public final class SubscriptionSlotTest {
    public static void main(String[] args) {
        ZeehoSubscriptionSlot<String> slot = new ZeehoSubscriptionSlot<>();
        Object old = slot.replace("old");
        Object current = slot.replace("current");
        slot.clear(old);
        if (!"current".equals(slot.get())) throw new AssertionError("old cleanup removed replacement");
        slot.clear(current);
        if (slot.get() != null) throw new AssertionError("current cleanup failed");
        System.out.println("SubscriptionSlotTest: 2 checks passed");
    }
}
