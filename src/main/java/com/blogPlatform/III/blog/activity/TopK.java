package com.blogPlatform.III.blog.activity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

// The k largest items of a collection, largest first.
// A min-heap of size k keeps the best k seen so far; its top is the weakest of them, so each new item is compared
// with one element and, if better, replaces it: O(n log k). Sorting everything to take the first k is O(n log n)
// and needs a copy of all n items. For n = 100,000 and k = 10: log k is about 3, log n about 17.
public final class TopK {

    private TopK() {
    }

    public static <T> List<T> largest(Iterable<T> items, int k, Comparator<? super T> order) {
        if (k <= 0) {
            return List.of();
        }
        PriorityQueue<T> heap = new PriorityQueue<>(k, order);   // natural "order": smallest on top
        for (T item : items) {
            if (heap.size() < k) {
                heap.add(item);
            } else if (order.compare(item, heap.peek()) > 0) {
                heap.poll();
                heap.add(item);
            }
        }
        List<T> result = new ArrayList<>(heap);
        result.sort(order.reversed());
        return result;
    }

    // the simple way, kept for the before/after benchmark
    public static <T> List<T> largestBySorting(List<T> items, int k, Comparator<? super T> order) {
        List<T> copy = new ArrayList<>(items);
        copy.sort(order.reversed());
        return copy.subList(0, Math.min(k, copy.size()));
    }
}
