CREATE TABLE "bookduet_own"."corrections" (
	"id" serial PRIMARY KEY NOT NULL,
	"user_id" integer NOT NULL,
	"book" text NOT NULL,
	"word" text NOT NULL,
	"said" text NOT NULL
);
--> statement-breakpoint
ALTER TABLE "bookduet_own"."made_books" ADD COLUMN "book" text;--> statement-breakpoint
CREATE UNIQUE INDEX "corrections_word" ON "bookduet_own"."corrections" USING btree ("user_id","book","word");