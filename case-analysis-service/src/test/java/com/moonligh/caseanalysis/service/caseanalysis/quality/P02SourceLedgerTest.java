package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentPageIndexLine;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import java.util.List;
import org.junit.jupiter.api.Test;

class P02SourceLedgerTest {

    @Test
    void extractsAttachmentCountPageAnchorsPaymentPhasesAndSourceIds() {
        AttachmentSyncPack contract = new AttachmentSyncPack();
        contract.setAttachmentId("att-contract");
        contract.setFileName("采购合同.pdf");
        contract.setFactPackJson("""
                {"attachmentId":"att-contract","facts":[
                 {"factId":"fact-31","type":"PAYMENT","pageFrom":3,"payload":{"phase":"3.1"}},
                 {"factId":"fact-32","type":"PAYMENT","pageFrom":3,"payload":{"phase":"3.2"}},
                 {"factId":"fact-33","type":"PAYMENT","pageFrom":3,"payload":{"phase":"3.3"}},
                 {"factId":"fact-34","type":"PAYMENT","pageFrom":3,"pageTo":4,"payload":{"phase":"3.4"}}
                ]}
                """);
        AttachmentPageIndexLine page = new AttachmentPageIndexLine();
        page.setPage(1);
        page.setLine("科普展品采购项目");
        contract.setPageIndex(List.of(page));

        AttachmentSyncPack collection = new AttachmentSyncPack();
        collection.setAttachmentId("att-collection");
        collection.setFileName("催款项目信息表.xlsx");
        collection.setFactPackJson("""
                {"attachmentId":"att-collection","facts":[
                 {"factId":"fact-arrears","type":"AMOUNT","pageFrom":1}
                ]}
                """);

        P02SourceLedger ledger = P02SourceLedger.from(List.of(contract, collection), null);

        assertEquals(2, ledger.attachmentCount());
        assertEquals(List.of("att-contract", "att-collection"), ledger.attachmentIds());
        assertEquals(List.of("3.1", "3.2", "3.3", "3.4"), ledger.paymentPhases());
        assertEquals(
                List.of("att-collection", "att-contract", "fact-31", "fact-32", "fact-33", "fact-34", "fact-arrears"),
                ledger.sourceIds());
        assertEquals(
                List.of("att-collection:p.1", "att-contract:p.1", "att-contract:p.3", "att-contract:p.3--4"),
                ledger.pageAnchors());
    }
}
