CREATE TABLE "bookduet_own"."library_books" (
	"book_id" integer PRIMARY KEY NOT NULL,
	"at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."switches" (
	"name" text PRIMARY KEY NOT NULL,
	"on" boolean NOT NULL
);
--> statement-breakpoint
ALTER TABLE "bookduet_own"."choices" ADD COLUMN "lists" boolean;--> statement-breakpoint
-- Open Library's file now brings many more books, and sites are asked by better names. So read it again, and ask again for what nobody had rated.
DELETE FROM "bookduet_own"."asked" WHERE "source" = 'openlibrary' AND "question" = 'file';
--> statement-breakpoint
DELETE FROM "bookduet_own"."facts" WHERE "ratings" = 0;
