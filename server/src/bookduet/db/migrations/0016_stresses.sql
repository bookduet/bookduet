CREATE TABLE "bookduet_own"."stresses" (
	"sentence" text PRIMARY KEY NOT NULL,
	"told" jsonb NOT NULL
);
--> statement-breakpoint
ALTER TABLE "bookduet_own"."made_books" ADD COLUMN "looked" boolean DEFAULT false NOT NULL;