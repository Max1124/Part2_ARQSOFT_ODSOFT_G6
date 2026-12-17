package pt.psoft.g1.psoftg1.bibliographicmanagement.services;

public interface BibliographicLookup {
    LookupResult retrieve(String isbn);
}
