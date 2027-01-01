package com.prometis.appbuilder.platform.application;

import jakarta.persistence.EntityManager;
import jakarta.persistence.metamodel.EntityType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/**
 * 애플리케이션 하나에 속한 행을 모든 테이블에서 지운다 (application 행 자신까지).
 * applicationId 가 있는 엔티티는 JPA 메타모델에서 찾아 지우므로 새 엔티티가 생겨도 자동으로 포함된다.
 * applicationId 가 없는 자식 테이블은 부모를 따라 지워야 해서 아래 목록에 직접 적는다
 * (빠뜨리면 ApplicationPurgeServiceTest 가 실패한다).
 * 사용자 계정(User)은 여러 애플리케이션이 함께 쓰므로 지우지 않고, 이 애플리케이션의 가입 정보(AppUser)만 지운다.
 */
@Component
@RequiredArgsConstructor
class ApplicationDataCleaner {
    private static final String APPLICATION_ID = "applicationId";
    private static final int ID_CHUNK_SIZE = 500;

    /** child 의 path 가 applicationId 를 가진 parent 의 id 를 가리킨다 */
    private record Child(String child, String path, String parent) {
    }

    private static final List<Child> CHILDREN = List.of(
            new Child("SchedulerJobHistory", "schedulerJob.id", "SchedulerJob"),
            new Child("SchedulerJobWorkflow", "schedulerJob.id", "SchedulerJob"),
            new Child("SchedulerJobWorkflow", "workflow.id", "Workflow"),
            new Child("WorkflowNode", "workflowId", "Workflow"),
            new Child("WorkflowEdge", "workflowId", "Workflow"),
            new Child("WorkflowCondition", "workflowId", "Workflow"),
            new Child("WorkflowErrorResponse", "workflowId", "Workflow"),
            new Child("WorkflowMerge", "workflowId", "Workflow"),
            new Child("WorkflowPermission", "workflow.id", "Workflow"),
            new Child("WorkflowIpGroup", "workflow.id", "Workflow"),
            new Child("WorkflowDomain", "workflow.id", "Workflow"),
            new Child("RestApiParameter", "restApiId", "RestApi"),
            new Child("IpAddress", "ipGroupId", "IpGroup"),
            new Child("CommonCode", "codeKind.id", "CommonCodeKind"),
            new Child("UserGroupPermission", "userGroup.id", "UserGroup"),
            new Child("UserGroupPermission", "permission.id", "Permission"),
            new Child("UserGroupUser", "userGroup.id", "UserGroup"),
            new Child("MenuPermission", "menu.id", "Menu"),
            new Child("PluginFile", "pluginSeq", "Plugin")
    );

    /** 부모 쪽에만 연결(@OneToMany + @JoinColumn)이 있어 부모의 컬렉션으로 찾아야 하는 자식 */
    private record OwnedCollection(String child, String parent, String collection) {
    }

    private static final List<OwnedCollection> OWNED_COLLECTIONS = List.of(
            new OwnedCollection("EntityColumn", "Entity", "entityColumns"),
            new OwnedCollection("QueryParam", "Query", "queryParams"),
            new OwnedCollection("RestClientBody", "RestClient", "body"),
            new OwnedCollection("RestClientHeader", "RestClient", "headers"),
            new OwnedCollection("RestClientQueryParam", "RestClient", "queryParams")
    );

    // applicationId 가 있지만 다른 엔티티를 외래키로 가리켜 먼저 지워야 하는 것 (Menu → ViewObject, PluginPath → Plugin)
    private static final List<String> DELETE_FIRST = List.of("Menu", "PluginPath");

    private final EntityManager entityManager;

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteAll(String applicationId) {
        entityManager.flush();

        for(Child child : CHILDREN) {
            execute("delete from " + child.child() + " c where c." + child.path()
                    + " in (select p.id from " + child.parent() + " p where p.applicationId = :applicationId)", applicationId);
        }
        for(OwnedCollection owned : OWNED_COLLECTIONS) {
            deleteOwned(owned, applicationId);
        }

        // 자기 자신을 가리키는 외래키는 한 번에 지울 때 순서가 보장되지 않아 먼저 끊는다
        execute("update Menu m set m.parentMenu = null where m.applicationId = :applicationId", applicationId);
        execute("update UserGroup g set g.parentUserGroup = null where g.applicationId = :applicationId", applicationId);

        for(String entity : DELETE_FIRST) {
            deleteByApplicationId(entity, applicationId);
        }

        Set<EntityType<?>> entities = entityManager.getMetamodel().getEntities();
        for(EntityType<?> entity : entities) {
            boolean hasApplicationId = entity.getAttributes().stream()
                    .anyMatch(attribute -> APPLICATION_ID.equals(attribute.getName()));
            if(hasApplicationId && !DELETE_FIRST.contains(entity.getName())) {
                deleteByApplicationId(entity.getName(), applicationId);
            }
        }

        // 벌크 삭제는 영속성 컨텍스트를 거치지 않으므로 남은 엔티티를 비운다
        entityManager.clear();
    }

    private void deleteByApplicationId(String entity, String applicationId) {
        execute("delete from " + entity + " e where e.applicationId = :applicationId", applicationId);
    }

    // 지우는 테이블을 같은 문장의 서브쿼리에서 다시 읽는 것은 DB 마다 지원이 달라 ID 를 먼저 읽는다
    private void deleteOwned(OwnedCollection owned, String applicationId) {
        List<Long> ids = entityManager.createQuery("select c.id from " + owned.parent() + " p join p." + owned.collection()
                        + " c where p.applicationId = :applicationId", Long.class)
                .setParameter(APPLICATION_ID, applicationId)
                .getResultList();

        for(int from = 0; from < ids.size(); from += ID_CHUNK_SIZE) {
            entityManager.createQuery("delete from " + owned.child() + " c where c.id in (:ids)")
                    .setParameter("ids", ids.subList(from, Math.min(from + ID_CHUNK_SIZE, ids.size())))
                    .executeUpdate();
        }
    }

    private void execute(String jpql, String applicationId) {
        entityManager.createQuery(jpql)
                .setParameter(APPLICATION_ID, applicationId)
                .executeUpdate();
    }
}
