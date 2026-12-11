package com.chequetrack.issued.service;

import com.chequetrack.audit.service.ChequeNumberLookup;
import com.chequetrack.issued.domain.IssuedCheque;
import com.chequetrack.issued.repository.IssuedChequeRepository;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class IssuedChequeNumberLookup implements ChequeNumberLookup {

    private final IssuedChequeRepository repository;

    public IssuedChequeNumberLookup(IssuedChequeRepository repository) {
        this.repository = repository;
    }

    @Override
    public String entityType() {
        return IssuedCheque.RECORD_TYPE;
    }

    @Override
    public List<Long> idsMatching(Long companyId, String likePattern) {
        return repository.findIdsByNumberLike(companyId, likePattern, MAX_IDS);
    }
}
