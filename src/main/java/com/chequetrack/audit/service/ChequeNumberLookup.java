package com.chequetrack.audit.service;

import java.util.List;

// Implemented by the cheque modules (received, issued), so the audit log can find cheques by number
// without depending on them.
public interface ChequeNumberLookup {

    /** Maximum ids one lookup returns; a search this wide should be narrowed anyway. */
    int MAX_IDS = 500;

    /** The audit entity type of these cheques, e.g. "ReceivedCheque". */
    String entityType();

    /**
     * Ids of the company's cheques whose number, without spaces and in lower case, matches {@code likePattern}
     * (an escaped LIKE pattern such as "%0001008%").
     */
    List<Long> idsMatching(Long companyId, String likePattern);
}
