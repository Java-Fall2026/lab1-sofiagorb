package ua.restaurant.repository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.restaurant.exception.DuplicateIdentityException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.stream.Stream;

public class GenericRepository<T> {

    private static final Logger log = LoggerFactory.getLogger(GenericRepository.class);

    private final String name;
    private final IdentityExtractor<T> extractor;
    private final Map<String, T> storage = new LinkedHashMap<>();
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    public GenericRepository(String name, IdentityExtractor<T> extractor) {
        if (name == null || name.isBlank()) {
            log.error("Repository name must not be null or blank");
            throw new IllegalArgumentException("Repository name must not be null or blank");
        }
        if (extractor == null) {
            log.error("IdentityExtractor must not be null for repository '{}'", name);
            throw new IllegalArgumentException("IdentityExtractor must not be null");
        }
        this.name = name;
        this.extractor = extractor;
    }

    public String getName() {
        return name;
    }

    public String identityOf(T item) {
        return validateAndExtractId(item);
    }

    public void add(T item) {
        String id = validateAndExtractId(item);
        lock.writeLock().lock();
        try {
            if (storage.containsKey(id)) {
                String message = String.format("Duplicate identity '%s' in repository '%s'", id, name);
                log.warn(message);
                throw new DuplicateIdentityException(message);
            }
            storage.put(id, item);
            log.info("Added item with identity '{}' to repository '{}'", id, name);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public boolean addIfAbsent(T item) {
        String id = validateAndExtractId(item);
        lock.writeLock().lock();
        try {
            if (storage.containsKey(id)) {
                log.warn("Duplicate identity '{}' ignored in repository '{}' (addIfAbsent)", id, name);
                return false;
            }
            storage.put(id, item);
            log.info("Added item with identity '{}' to repository '{}' (addIfAbsent)", id, name);
            return true;
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void addAll(Collection<? extends T> items) {
        if (items == null) {
            log.error("Cannot add null collection to repository '{}'", name);
            throw new IllegalArgumentException("Collection must not be null");
        }
        lock.writeLock().lock();
        try {
            for (T item : items) {
                add(item);
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public T replace(T item) {
        String id = validateAndExtractId(item);
        lock.writeLock().lock();
        try {
            if (!storage.containsKey(id)) {
                String message = String.format("Item with identity '%s' not found in repository '%s'", id, name);
                log.warn(message);
                throw new NoSuchElementException(message);
            }
            storage.put(id, item);
            log.info("Replaced item with identity '{}' in repository '{}'", id, name);
            return item;
        } finally {
            lock.writeLock().unlock();
        }
    }
    public Optional<T> findByIdentity(String identity) {
        if (identity == null || identity.isBlank()) {
            log.warn("Search called with null or blank identity in repository '{}'", name);
            return Optional.empty();
        }
        lock.readLock().lock();
        try {
            T found = storage.get(identity);
            if (found != null) {
                log.info("Found item with identity '{}' in repository '{}'", identity, name);
            } else {
                log.warn("Item with identity '{}' not found in repository '{}'", identity, name);
            }
            return Optional.ofNullable(found);
        } finally {
            lock.readLock().unlock();
        }
    }

    public boolean removeByIdentity(String identity) {
        if (identity == null || identity.isBlank()) {
            log.warn("Remove called with null or blank identity in repository '{}'", name);
            return false;
        }
        lock.writeLock().lock();
        try {
            T removed = storage.remove(identity);
            if (removed != null) {
                log.info("Removed item with identity '{}' from repository '{}'", identity, name);
                return true;
            }
            log.warn("Attempted to remove non-existent identity '{}' from repository '{}'", identity, name);
            return false;
        } finally {
            lock.writeLock().unlock();
        }
    }

    public boolean remove(T item) {
        String id = validateAndExtractId(item);
        return removeByIdentity(id);
    }

    public List<T> findAll() {
        lock.readLock().lock();
        try {
            return Collections.unmodifiableList(new ArrayList<>(storage.values()));
        } finally {
            lock.readLock().unlock();
        }
    }

    public Stream<T> stream() {
        return findAll().stream();
    }

    public List<T> findAllSorted(Comparator<T> comparator) {
        if (comparator == null) {
            log.error("Comparator must not be null in repository '{}'", name);
            throw new IllegalArgumentException("Comparator must not be null");
        }
        lock.readLock().lock();
        try {
            List<T> sorted = storage.values().stream()
                    .sorted(comparator)
                    .toList();
            log.info("Sorted {} items in repository '{}' using custom comparator", sorted.size(), name);
            return sorted;
        } finally {
            lock.readLock().unlock();
        }
    }

    public List<T> findAllSortedByIdentity(SortOrder order) {
        if (order == null) {
            log.error("SortOrder must not be null in repository '{}'", name);
            throw new IllegalArgumentException("SortOrder must not be null");
        }
        lock.readLock().lock();
        try {
            var comparator = Map.Entry.<String, T>comparingByKey();
            if (order == SortOrder.DESC) {
                comparator = comparator.reversed();
            }
            List<T> sorted = storage.entrySet().stream()
                    .sorted(comparator)
                    .map(Map.Entry::getValue)
                    .toList();
            log.info("Sorted {} items by identity ({}) in repository '{}'", sorted.size(), order, name);
            return sorted;
        } finally {
            lock.readLock().unlock();
        }
    }

    public int size() {
        lock.readLock().lock();
        try {
            return storage.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    private String validateAndExtractId(T item) {
        if (item == null) {
            log.error("Null item passed to repository '{}'", name);
            throw new IllegalArgumentException("Item must not be null");
        }
        String id = extractor.identityOf(item);
        if (id == null || id.isBlank()) {
            log.error("Extracted identity is null or blank in repository '{}'", name);
            throw new IllegalArgumentException("Identity must not be null or blank");
        }
        return id;
    }
}