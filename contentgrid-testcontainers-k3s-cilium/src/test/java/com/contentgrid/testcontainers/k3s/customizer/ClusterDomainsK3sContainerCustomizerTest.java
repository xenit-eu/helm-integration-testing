package com.contentgrid.testcontainers.k3s.customizer;

import static org.assertj.core.api.Assertions.assertThat;

import com.contentgrid.testcontainers.k3s.customizer.ClusterDomainsK3sContainerCustomizer.ResolutionTarget;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.readiness.Readiness;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;

class ClusterDomainsK3sContainerCustomizerTest extends AbstractK3sContainerCustomizerTest {
    @Test
    void bridgeIp() {
        var kubernetesClient = createContainer(customizers -> {
            customizers.configure(ClusterDomainsK3sContainerCustomizer.class, dns -> dns.withDomains("cluster-domains.test", "example.net"));
        });
        waitForCoredns(kubernetesClient);

        assertScript(kubernetesClient, "nicolaka/netshoot", """
                set -ex
                [[ "$(dig a cluster-domains.test +short)" == "172.17.0.1" ]]
                [[ "$(dig a example.net +short)" == "172.17.0.1" ]]
        """);
    }

    @Test
    void noDomains() {
        var kubernetesClient = createContainer(customizers -> {
            customizers.configure(ClusterDomainsK3sContainerCustomizer.class);
        });

        assertThat(kubernetesClient.configMaps()
                .inNamespace("kube-system")
                .withName("coredns-custom")
                .get()).isNull();
    }

    @Test
    void nodeIp() {
        var container = createContainerOnly(customizers -> {
            customizers.configure(ClusterDomainsK3sContainerCustomizer.class, dns -> dns.withDomains("cluster-domains.test", "example.net").withResolution(
                    ResolutionTarget.INTERNAL_NODE_IP));
        });

        var client = createClientFromContainer(container);
        waitForCoredns(client);

        assertScript(client, "nicolaka/netshoot", """
                set -ex
                node_ip="$(dig a %s +short)"
                [[ -n "$node_ip" ]]
                [[ "$(dig a cluster-domains.test +short)" == "$node_ip" ]]
                [[ "$(dig a example.net +short)" == "$node_ip" ]]
                """.formatted(container.getContainerInfo().getConfig().getHostName()));

    }

    private void waitForCoredns(KubernetesClient client) {
        Awaitility.await()
                .atMost(2, TimeUnit.MINUTES)
                .pollInterval(1, TimeUnit.SECONDS)
                .untilAsserted(() -> {
                    var deployment = client.apps().deployments()
                            .inNamespace("kube-system")
                            .withName("coredns")
                            .get();
                    assertThat(deployment).as("CoreDNS deployment").isNotNull();
                    assertThat(Readiness.isDeploymentReady(deployment)).isTrue();
                });
    }

}