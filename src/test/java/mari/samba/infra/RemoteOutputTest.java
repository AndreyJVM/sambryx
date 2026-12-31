package mari.samba.infra;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import mari.samba.core.SambaCommandException;
import org.junit.jupiter.api.Test;

class RemoteOutputTest {
    @Test
    void rejectsOverflowWithoutReturningPartialText() throws Exception {
        LimitedOutput stream = new LimitedOutput(4);
        stream.write("abcd".getBytes(StandardCharsets.UTF_8));
        assertEquals("abcd", stream.text());
        stream.write(42);
        assertThrows(SambaCommandException.class, stream::text);
        LimitedOutput bulk = new LimitedOutput(1);
        bulk.write(new byte[1024]);
        assertThrows(SambaCommandException.class, bulk::text);
    }

    @Test
    void failedListingCannotBecomeSuccessfulEmptyOrPartialOutput() throws Exception {
        for (String response : new String[] {"return 0", "return 7", "echo partial; return 7"}) {
            String script =
                    "sudo() { " + response + "; }; export -f sudo; " + LinuxCommands.findDirectories("/srv/test");
            Process process = new ProcessBuilder("bash", "-c", script).start();
            assertEquals(response.endsWith("0") ? 0 : 7, process.waitFor());
        }
    }
}
