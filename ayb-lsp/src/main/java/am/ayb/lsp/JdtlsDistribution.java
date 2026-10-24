package am.ayb.lsp;

import java.net.URI;

/** A pinned Eclipse JDT Language Server release and the checksum Eclipse publishes for it. */
public record JdtlsDistribution(String version, URI downloadUri, String sha256) {

    public static final JdtlsDistribution PINNED = new JdtlsDistribution(
            "1.63.0",
            URI.create("https://download.eclipse.org/jdtls/milestones/1.63.0/jdt-language-server-1.63.0-202610191322.tar.gz"),
            "b1f2abe0b3cccb462cf64fb4a5587c7d09df60cf8be7748b152cbd89d018bdc4");

    public String directoryName() {
        return "jdtls-" + version;
    }
}
