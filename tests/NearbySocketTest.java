import com.th4rv4.zukinav.ui.NearbySocket;
import java.net.MulticastSocket;

public class NearbySocketTest {
    public static void main(String[] args) throws Exception {
        int port = 47821;
        try (MulticastSocket first = NearbySocket.open(port);
             MulticastSocket second = NearbySocket.open(port)) {
            if (first.getLocalPort() != port || second.getLocalPort() != port
                || first.getTimeToLive() != 1 || !first.getReuseAddress()
                || !second.getReuseAddress()) throw new AssertionError("Unbound or incorrect local socket");
        }
        try (MulticastSocket reopened = NearbySocket.open(port)) {
            if (reopened.getLocalPort() != port) throw new AssertionError("Cannot reopen local socket");
        }
        try {
            NearbySocket.open(-1);
            throw new AssertionError("Invalid port unexpectedly accepted");
        } catch (IllegalArgumentException expected) {}
        System.out.println("PASS: actual bound multicast socket, shared port reuse, rejoin, TTL 1, invalid port rejection");
    }
}
