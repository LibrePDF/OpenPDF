package org.openpdf.swing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class ImageLoadWorkerTest {

    @Test
    @Timeout(10)
    void workerRunsOnNamedVirtualThreadAndStopsOnKill() throws InterruptedException {
        ImageLoadQueue queue = new ImageLoadQueue();

        Thread worker = ImageLoadWorker.start(queue);

        assertThat(worker.isVirtual()).isTrue();
        assertThat(worker.isDaemon()).isTrue();
        assertThat(worker.getName()).startsWith("ImageLoadWorker(");

        queue.kill();

        assertThat(worker.join(Duration.ofSeconds(5))).isTrue();
    }
}
