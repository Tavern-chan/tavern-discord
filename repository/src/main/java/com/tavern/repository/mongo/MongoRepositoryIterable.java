package com.tavern.repository.mongo;

import com.mongodb.client.MongoIterable;
import com.tavern.domain.model.repository.RepositoryIterable;

import java.util.Collection;
import java.util.Iterator;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Repository iterable backed by a mongo query
 * @param <T> The item type
 */
public class MongoRepositoryIterable<T> implements RepositoryIterable<T> {
    private final MongoIterable<T> iterable;

    public MongoRepositoryIterable(MongoIterable<T> iterable) {
        this.iterable = iterable;
    }

    @Override
    public Optional<T> first() {
        return Optional.ofNullable(iterable.first());
    }

    @Override
    public <C extends Collection<T>> C into(Supplier<C> collectionSupplier) {
        return into(collectionSupplier.get());
    }

    @Override
    public <C extends Collection<T>> C into(C collection) {
        return iterable.into(collection);
    }

    @Override
    public Iterator<T> iterator() {
        return iterable.iterator();
    }
}
