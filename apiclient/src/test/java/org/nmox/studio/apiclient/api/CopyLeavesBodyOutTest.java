package org.nmox.studio.apiclient.api;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;

/** The window says that a GET goes out without its body; what is copied agrees with it. */
class CopyLeavesBodyOutTest {

    private static Request get() {
        Request r = new Request();
        r.method = "GET";
        r.url = "http://localhost:1/x";
        r.body = "{\"q\":1}";
        assertThat(ApiClient.leavesBodyOut(r)).isTrue();
        assertThat(ApiClient.build(r, Map.of()).bodyPublisher().map(b -> b.contentLength()).orElse(0L)).isZero();
        return r;
    }

    @Test
    @DisplayName("Copy as curl leaves out the text that Send leaves out")
    void curl() {
        assertThat(CurlCodec.render(get(), Map.of())).doesNotContain("--data");
    }

    @Test
    @DisplayName("Copy as fetch does too: a browser refuses a GET with a body")
    void fetch() {
        assertThat(FetchCodec.render(get(), Map.of())).doesNotContain("body:");
    }
}
