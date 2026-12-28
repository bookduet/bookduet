-- Books are told apart and asked for by better names now, so ask again about those that no site knew.
DELETE FROM "bookduet_own"."facts" USING "bookduet_own"."works" WHERE "works"."id" = "facts"."work_id" AND NOT "works"."known";
