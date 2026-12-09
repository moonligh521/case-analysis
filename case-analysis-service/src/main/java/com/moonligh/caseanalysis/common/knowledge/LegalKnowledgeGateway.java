package com.moonligh.caseanalysis.common.knowledge;

public interface LegalKnowledgeGateway {

    KnowledgeSnapshot search(KnowledgeQuery query);
}
