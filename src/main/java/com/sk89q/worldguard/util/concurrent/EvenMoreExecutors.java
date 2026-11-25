/*
 * WorldGuard, a suite of tools for Minecraft
 * Copyright (C) sk89q <http://www.sk89q.com>
 * Copyright (C) WorldGuard team and contributors
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License
 * for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package com.sk89q.worldguard.util.concurrent;

import com.google.common.util.concurrent.ThreadFactoryBuilder;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Provides additional executors.
 */
public final class EvenMoreExecutors {

    private EvenMoreExecutors() {
    }

    /**
     * Creates a thread pool that creates new threads as needed up to
     * a maximum number of threads, but will reuse previously constructed
     * threads when they are available.
     *
     * @param minThreads the minimum number of threads to have at a given time
     * @param maxThreads the maximum number of threads to have at a given time
     * @param queueSize the size of the queue before new submissions are rejected
     * @return the newly created thread pool
     */
    public static ExecutorService newBoundedCachedThreadPool(int minThreads, int maxThreads, int queueSize) {
        return newBoundedCachedThreadPool(minThreads, maxThreads, queueSize, null);}

    /**
     * Creates a thread pool that creates new threads as needed up to
     * a maximum number of threads, but will reuse previously constructed
     * threads when they are available.
     *
     * <p>Workers are daemon threads. Shut the pool down when its owner stops so idle
     * workers exit immediately. A task that ignores interruption does not keep the
     * process alive.</p>
     *
     * @param minThreads the minimum number of threads to have at a given time
     * @param maxThreads the maximum number of threads to have at a given time
     * @param queueSize the size of the queue before new submissions are rejected
     * @param threadFormat thread name formatter, or {@code null} to keep the default names
     * @return the newly created thread pool
     */
    public static ExecutorService newBoundedCachedThreadPool(int minThreads, int maxThreads, int queueSize, String threadFormat) {
        ThreadPoolExecutor threadPoolExecutor = new ThreadPoolExecutor(
                minThreads, maxThreads,
                60L, TimeUnit.SECONDS,
                new LinkedBlockingDeque<>(queueSize));
        threadPoolExecutor.allowCoreThreadTimeOut(true);
        // 工作线程是守护线程：停服时若任务不响应中断，也不会把 JVM 留住。
        // 调用方仍须在所属组件停止时 shutdown 线程池，空闲线程才会立刻退出。
        ThreadFactoryBuilder builder = new ThreadFactoryBuilder().setDaemon(true);
        if (threadFormat != null) {
            builder.setNameFormat(threadFormat);
        }
        threadPoolExecutor.setThreadFactory(builder.build());
        return threadPoolExecutor;
    }

}
