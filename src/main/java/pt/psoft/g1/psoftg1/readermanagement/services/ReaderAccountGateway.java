package pt.psoft.g1.psoftg1.readermanagement.services;

import pt.psoft.g1.psoftg1.usermanagement.model.Reader;

/** Optional boundary used when account ownership is deployed in Users/Auth. */
public interface ReaderAccountGateway {
    Reader register(CreateReaderRequest request);
    void update(long userId, UpdateReaderRequest request);
}
