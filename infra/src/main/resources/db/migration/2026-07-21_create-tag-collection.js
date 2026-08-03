// Feature "Tags" (Phase 1).
//
// A tag is a per-owner label with an at-most-1-level hierarchy (`parentId` points to a root
// tag, never to another subtag). Deletion is logical (`deleted`/`deletedAt`).
//
// This migration creates the collection and the indexes backing:
//  - `{ ownerId, deleted }`  -> TagMongoRepository.findAllByOwnerIdAndDeletedFalse
//  - `{ ownerId, parentId }` -> hierarchy lookups (children of a given tag)

db.createCollection("tag");

db.tag.createIndex(
  { ownerId: 1, deleted: 1 },
  { name: "tag_owner_deleted_idx" }
);

db.tag.createIndex(
  { ownerId: 1, parentId: 1 },
  { name: "tag_owner_parent_idx" }
);
