package ste.uzzo.mcp.client;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import ste.uzzo.mcp.MdnsTestSupport;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.AiServices;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The LangChain4j tool provider (discovery/US-000017), used by a real AiServices service
 * whose chat model is a fake that asks for one tool call and then repeats the tool's answer.
 */
class ServerToolProviderTest {

    interface Assistant {
        String chat(String message);
    }

    /** Asks for the tool {@code tool}, then answers with what the tool returned. */
    static final class CallingModel implements ChatModel {

        final List<ChatRequest> requests = new ArrayList<>();
        private final String tool;
        private final String arguments;

        CallingModel(String tool) {
            this(tool, "{}");
        }

        CallingModel(String tool, String arguments) {
            this.tool = tool;
            this.arguments = arguments;
        }

        @Override
        public ChatResponse doChat(ChatRequest request) {
            requests.add(request);
            ChatMessage last = request.messages().get(request.messages().size() - 1);
            AiMessage answer = last instanceof ToolExecutionResultMessage result
                ? AiMessage.from("The tool said: " + result.text())
                : AiMessage.from(ToolExecutionRequest.builder().id("call-1").name(tool).arguments(arguments).build());
            return ChatResponse.builder().aiMessage(answer).build();
        }

        List<String> offeredTools() {
            return requests.get(0).toolSpecifications().stream().map(ToolSpecification::name).toList();
        }
    }

    @TempDir
    Path one;

    @TempDir
    Path two;

    @Test
    void service_calls_a_tool_of_the_server_at_an_explicit_url() throws Exception {
        try (RunningServer server = RunningServer.start(one, "Echo")) {
            ServerToolProvider provider = server.createProvider();
            CallingModel model = new CallingModel("Echo");

            String answer = assistant(model, provider).chat("say hello");

            then(answer).isEqualTo("The tool said: hello from the jar");
            then(model.offeredTools()).containsExactlyInAnyOrder("RegisterAgent", "Echo");
        }
    }

    @Test
    void service_receives_the_tool_error_of_the_server_and_the_provider_stays_usable() throws Exception {
        try (RunningServer server = RunningServer.start(one, "Echo", "Boom")) {
            ServerToolProvider provider = server.createProvider();

            String failed = assistant(new CallingModel("Boom"), provider).chat("break it");
            String worked = assistant(new CallingModel("Echo"), provider).chat("say hello");

            then(failed).contains("Tool Boom: execution failed: secret internal detail");
            then(worked).isEqualTo("The tool said: hello from the jar");
        }
    }

    @Test
    void invalid_arguments_are_reported_to_the_model_as_a_tool_error_and_the_session_stays_open() throws Exception {
        try (RunningServer server = RunningServer.start(one, "Echo")) {
            ServerToolProvider provider = server.createProvider();

            String failed = assistant(new CallingModel("Echo", "{\"path\":\"/tmp\"}"), provider).chat("bad call");
            String worked = assistant(new CallingModel("Echo"), provider).chat("say hello");

            then(failed).contains("path").doesNotContain("cannot be reached").doesNotContain(server.url());
            then(worked).isEqualTo("The tool said: hello from the jar");
        }
    }

    @Test
    void sandbox_denial_is_passed_through_as_tool_error_not_server_unavailable() throws Exception {
        // This test requires a server with sandbox enabled (see ServerUnderSandboxTest).
        // The test server in this class runs without sandbox to avoid restricting the test's HTTP client.
        org.junit.jupiter.api.Assumptions.assumeTrue(false, "requires sandbox-enabled server");
    }

    @Test
    void stopped_server_is_reported_to_the_model_as_a_tool_error_naming_the_endpoint() throws Exception {
        String url;
        ServerToolProvider provider;
        try (RunningServer server = RunningServer.start(one, "Echo")) {
            url = server.url();
            provider = server.createProvider();
            then(assistant(new CallingModel("Echo"), provider).chat("first")).isEqualTo("The tool said: hello from the jar");
        }

        try (provider) {
            // the server is stopped now
            String answer = assistant(new CallingModel("Echo"), provider).chat("second");

            then(answer).startsWith("The tool said: Tool Echo failed").contains(url);
        }
    }

    @Test
    void errors_that_are_not_a_lost_connection_leave_the_session_open() {
        ToolExecutionRequest request = ToolExecutionRequest.builder().id("1").name("Echo").arguments("{}").build();
        java.net.URI endpoint = java.net.URI.create("http://localhost:1/mcp");
        dev.langchain4j.exception.ToolExecutionException blank = new dev.langchain4j.exception.ToolExecutionException("");
        dev.langchain4j.exception.ToolExecutionException jsonRpc = new dev.langchain4j.exception.ToolExecutionException("boom", -32000);
        dev.langchain4j.exception.ToolExecutionException timeout = new dev.langchain4j.exception.ToolExecutionException(
            "timed out", new java.util.concurrent.TimeoutException("60s"));
        dev.langchain4j.exception.ToolExecutionException lost = new dev.langchain4j.exception.ToolExecutionException(
            "failed", new java.io.IOException("Connection refused"));

        then(ServerToolProvider.classify(request, endpoint, blank)).isSameAs(blank);
        then(ServerToolProvider.classify(request, endpoint, jsonRpc)).isSameAs(jsonRpc);
        then(ServerToolProvider.classify(request, endpoint, timeout)).isSameAs(timeout);
        then(ServerToolProvider.classify(request, endpoint, lost)).isInstanceOf(ServerUnavailableException.class);
    }

    @Test
    void only_a_lost_connection_is_server_unavailable_whatever_the_wrapping() {
        ToolExecutionRequest request = ToolExecutionRequest.builder().id("1").name("Search").arguments("{}").build();
        java.net.URI endpoint = java.net.URI.create("http://localhost:1/mcp");
        String validation = "Tool (Search) input validation failed: Validation failed: JSON schema validation errors: "
            + "[: property 'path' is not defined in the schema and the schema does not allow additional properties]";
        dev.langchain4j.exception.ToolExecutionException application =
            new dev.langchain4j.mcp.client.McpApplicationErrorException(validation);
        dev.langchain4j.exception.ToolExecutionException wrappedApplication = new dev.langchain4j.exception.ToolExecutionException(
            new java.util.concurrent.CompletionException(new dev.langchain4j.mcp.client.McpApplicationErrorException(validation)));
        dev.langchain4j.exception.ToolExecutionException wrappedMessage = new dev.langchain4j.exception.ToolExecutionException(
            new java.util.concurrent.CompletionException(new RuntimeException(validation)));
        dev.langchain4j.exception.ToolExecutionException httpError = new dev.langchain4j.exception.ToolExecutionException(
            new dev.langchain4j.exception.HttpException(500, "Internal Server Error"));
        dev.langchain4j.exception.ToolExecutionException sessionGone = new dev.langchain4j.exception.ToolExecutionException(
            new dev.langchain4j.exception.HttpException(404, "Session expired again after reinitialization"));
        dev.langchain4j.exception.ToolExecutionException refused = new dev.langchain4j.exception.ToolExecutionException(
            new java.util.concurrent.CompletionException(new java.net.ConnectException("Connection refused")));
        dev.langchain4j.exception.ToolExecutionException closed = new dev.langchain4j.exception.ToolExecutionException(
            new IllegalStateException("Operation cancelled due to transport failure: stream closed"));

        then(ServerToolProvider.classify(request, endpoint, application)).isSameAs(application);
        then(ServerToolProvider.classify(request, endpoint, wrappedApplication)).isSameAs(wrappedApplication);
        then(ServerToolProvider.classify(request, endpoint, wrappedMessage)).isSameAs(wrappedMessage);
        then(ServerToolProvider.classify(request, endpoint, httpError)).isSameAs(httpError);
        then(ServerToolProvider.classify(request, endpoint, sessionGone)).isInstanceOf(ServerUnavailableException.class);
        then(ServerToolProvider.classify(request, endpoint, refused))
            .isInstanceOf(ServerUnavailableException.class).hasMessageContaining("Connection refused");
        then(ServerToolProvider.classify(request, endpoint, closed)).isInstanceOf(ServerUnavailableException.class);
    }

    @Test
    void provider_for_an_unreachable_url_fails_with_an_error_naming_it() {
        thenThrownBy(() -> ServerToolProvider.of("http://localhost:1/mcp"))
            .isInstanceOf(ServerConnectionException.class)
            .hasMessageContaining("http://localhost:1/mcp");
    }

    // --------------------------------------------------- with discovery (multicast)

    @Test
    void provider_for_the_server_the_caller_chose_offers_only_its_tools() throws Exception {
        assumeTrue(MulticastNetwork.available(), "no multicast-capable network interface");

        try (RunningServer first = RunningServer.start(one, "Echo");
             RunningServer second = RunningServer.start(two, "Other")) {
            MulticastNetwork.awaitAdvertised(first.port(), second.port());
            DiscoveredServer chosen = ServerDiscovery.discover(Duration.ofSeconds(3), MdnsTestSupport.LOOPBACK).stream()
                .filter(s -> s.port() == second.port()).findFirst().orElseThrow();
            CallingModel model = new CallingModel("Other");

            try (ServerToolProvider provider = second.createProvider()) {
                String answer = assistant(model, provider).chat("who are you");

                then(answer).isEqualTo("The tool said: I am Other");
                then(model.offeredTools()).containsExactlyInAnyOrder("RegisterAgent", "Other");
            }
            then(first.running()).isTrue();
        }
    }

    @Test
    void no_discovered_server_fails_with_the_discovery_error() {
        assumeTrue(MulticastNetwork.available(), "no multicast-capable network interface");
        assumeTrue(ServerDiscovery.discover(Duration.ofSeconds(1)).isEmpty(), "other servers are advertised");

        thenThrownBy(() -> ServerToolProvider.discover(Duration.ofSeconds(2))).isInstanceOf(ServerNotFoundException.class);
    }

    private static Assistant assistant(ChatModel model, ServerToolProvider provider) {
        return AiServices.builder(Assistant.class).chatModel(model).toolProvider(provider).build();
    }
}