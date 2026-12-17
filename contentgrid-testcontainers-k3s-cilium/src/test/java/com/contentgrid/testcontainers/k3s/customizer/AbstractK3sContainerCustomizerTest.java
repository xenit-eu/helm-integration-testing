package com.contentgrid.testcontainers.k3s.customizer;

import com.contentgrid.junit.jupiter.k8s.wait.KubernetesResourceWaiter;
import com.contentgrid.junit.jupiter.k8s.resource.ResourceMatcher;
import com.contentgrid.testcontainers.k3s.CustomizableK3sContainer;
import io.fabric8.kubernetes.api.model.ConfigMapBuilder;
import io.fabric8.kubernetes.api.model.NamespaceBuilder;
import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.fabric8.kubernetes.api.model.batch.v1.JobBuilder;
import io.fabric8.kubernetes.client.Config;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.KubernetesClientBuilder;
import java.util.LinkedList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.AfterEach;
import org.testcontainers.containers.output.Slf4jLogConsumer;
import org.testcontainers.k3s.K3sContainer;
import org.testcontainers.lifecycle.Startable;
import org.testcontainers.utility.DockerImageName;

@Slf4j
public abstract class AbstractK3sContainerCustomizerTest {
    private final List<Startable> containers = new LinkedList<>();

    protected KubernetesClient createContainer(Consumer<K3sContainerCustomizers> configuration) {
        return createClientFromContainer(createContainerOnly(configuration));
    }

    protected K3sContainer createContainerOnly(Consumer<K3sContainerCustomizers> configuration) {
        var container = new CustomizableK3sContainer(DockerImageName.parse("rancher/k3s:v1.34.12-k3s1"));
        configuration.accept(container);
        containers.add(container);
        container.withLogConsumer(new Slf4jLogConsumer(log, true));
        container.start();
        return container;
    }

    protected KubernetesClient createClientFromContainer(K3sContainer container) {
        var config = Config.fromKubeconfig(container.getKubeConfigYaml());
        return new KubernetesClientBuilder().withConfig(config).build();
    }

    protected void assertScript(KubernetesClient kubernetesClient, String image, String shell) {
        assertScript(kubernetesClient, image, shell, UnaryOperator.identity());
    }

    protected void assertScript(KubernetesClient kubernetesClient, String image, String shell, UnaryOperator<Job> configuration) {
        var ns = kubernetesClient.namespaces()
                .resource(new NamespaceBuilder()
                        .withNewMetadata()
                        .withGenerateName("run-script-")
                        .endMetadata()
                        .build())
                .create();

        var configmap = kubernetesClient.configMaps()
                .inNamespace(ns.getMetadata().getName())
                .resource(new ConfigMapBuilder()
                        .withNewMetadata()
                        .withGenerateName("run-script-")
                        .endMetadata()
                        .addToData("script.sh", shell)
                        .build())
                .create();
        var uuid = UUID.randomUUID();


        var job = kubernetesClient.batch().v1().jobs()
                .inNamespace(ns.getMetadata().getName())
                .resource(configuration.apply(new JobBuilder()
                        .withNewMetadata()
                        .withGenerateName("run-script-")
                        .endMetadata()
                        .withNewSpec()
                        .withNewTemplate()
                        .withNewSpec()
                        .withRestartPolicy("OnFailure")
                        .addNewContainer()
                        .withName("test")
                        .withImage(image)
                        .withCommand("bash", "/opt/"+uuid+"/script.sh")
                        .addNewVolumeMount()
                        .withName("script")
                        .withMountPath("/opt/"+uuid)
                        .endVolumeMount()
                        .endContainer()
                        .addNewVolume()
                        .withName("script")
                        .withNewConfigMap()
                        .withName(configmap.getMetadata().getName())
                        .endConfigMap()
                        .endVolume()
                        .endSpec()
                        .endTemplate()
                        .endSpec()
                        .build()
                ))
                .create();


        new KubernetesResourceWaiter(kubernetesClient)
                .jobs(ResourceMatcher.named(job.getMetadata().getName()).inNamespace(ns.getMetadata().getName()))
                // Allow time for slow cold image pulls without leaving the wait unbounded
                .await(await -> await.atMost(2, TimeUnit.MINUTES))
                .close();

        kubernetesClient.namespaces().withName(ns.getMetadata().getName()).delete();
    }

    @AfterEach
    void shutdownContainers() {
        containers.forEach(Startable::stop);
        containers.clear();
    }

}
