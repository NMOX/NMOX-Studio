package org.nmox.studio.apiclient.api;

import java.net.ConnectException;
import java.nio.channels.UnresolvedAddressException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** A failure is told in words and not by the name of a Java class. */
class WhyNoAnswerTest {

    @Test
    @DisplayName("a server that is not running and a name that does not exist are told apart, in words")
    void inWords() {
        ConnectException unknown = new ConnectException();
        unknown.initCause(new ConnectException().initCause(new UnresolvedAddressException()));
        assertThat(ApiClient.why(unknown)).isEqualTo("There is no server by this name.");
        assertThat(ApiClient.why(new ConnectException())).isEqualTo("Nothing answers at this address. If the server is your own, start it first.");
        assertThat(ApiClient.why(new ConnectException("Network is unreachable")))
                .as("what the system says of itself is kept").isEqualTo("Network is unreachable");
    }
}
