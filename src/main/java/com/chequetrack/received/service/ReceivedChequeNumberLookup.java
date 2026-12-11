package com.chequetrack.received.service;

import com.chequetrack.audit.service.ChequeNumberLookup;
import com.chequetrack.received.domain.ReceivedCheque;
import com.chequetrack.received.repository.ReceivedChequeRepository;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ReceivedChequeNumberLookup implements ChequeNumberLookup {

    private final ReceivedChequeRepository repository;

    public ReceivedChequeNumberLookup(ReceivedChequeRepository repository) {
        this.repository = repository;
    }

    @Override
    public String entityType() {
        return ReceivedCheque.RECORD_TYPE;
    }

    @Override
    public List<Long> idsMatching(Long companyId, String likePattern) {
        return repository.findIdsByNumberLike(companyId, likePattern, MAX_IDS);
    }
}
