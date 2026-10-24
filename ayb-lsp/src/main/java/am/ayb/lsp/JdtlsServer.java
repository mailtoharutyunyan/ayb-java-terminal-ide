package am.ayb.lsp;

import org.eclipse.lsp4j.jsonrpc.services.JsonRequest;
import org.eclipse.lsp4j.services.LanguageServer;

import java.util.concurrent.CompletableFuture;

/** The standard language server interface plus the jdtls requests Ayb uses. */
interface JdtlsServer extends LanguageServer {

    /** Builds the workspace; jdtls answers with FAILED, SUCCEED, WITH_ERROR or CANCELLED. */
    @JsonRequest("java/buildWorkspace")
    CompletableFuture<Object> buildWorkspace(boolean forceRebuild);
}
