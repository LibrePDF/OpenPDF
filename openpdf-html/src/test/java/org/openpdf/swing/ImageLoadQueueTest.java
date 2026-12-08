package org.openpdf.swing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class ImageLoadQueueTest {

    @Test
    void returnsTheItemQueuedLastFirst() throws InterruptedException {
        ImageLoadQueue queue = new ImageLoadQueue();
        queue.addToQueue(null, "a.png", null, -1, -1);
        queue.addToQueue(null, "b.png", null, -1, -1);

        assertThat(queue.size()).isEqualTo(2);
        assertThat(queue.getTask()._uri).isEqualTo("b.png");
        assertThat(queue.getTask()._uri).isEqualTo("a.png");
        assertThat(queue.size()).isZero();
    }

    @Test
    @Timeout(10)
    void blocksUntilAnItemIsQueued() throws Exception {
        ImageLoadQueue queue = new ImageLoadQueue();
        CompletableFuture<ImageLoadItem> task = CompletableFuture.supplyAsync(() -> {
            try {
                return queue.getTask();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        queue.addToQueue(null, "a.png", null, -1, -1);

        assertThat(task.get(5, TimeUnit.SECONDS)._uri).isEqualTo("a.png");
    }

    @Test
    void killSwitchIsReturnedToEveryWorker() throws InterruptedException {
        ImageLoadQueue queue = new ImageLoadQueue();
        queue.addToQueue(null, "a.png", null, -1, -1);
        queue.kill();

        assertThat(ImageLoadQueue.isKillSwitch(queue.getTask())).isTrue();
        assertThat(ImageLoadQueue.isKillSwitch(queue.getTask())).isTrue();
    }

    @Test
    void resetRemovesAllItems() {
        ImageLoadQueue queue = new ImageLoadQueue();
        queue.addToQueue(null, "a.png", null, -1, -1);
        queue.reset();

        assertThat(queue.size()).isZero();
    }
}
