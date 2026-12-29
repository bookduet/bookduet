CREATE TABLE "bookduet_own"."made_books" (
	"id" serial PRIMARY KEY NOT NULL,
	"user_id" integer NOT NULL,
	"key" text NOT NULL,
	"title" text NOT NULL,
	"author" text NOT NULL,
	"voice" text NOT NULL,
	"at_night" boolean NOT NULL,
	"state" text NOT NULL,
	"asked_at" timestamp with time zone DEFAULT now() NOT NULL,
	"chapters" jsonb NOT NULL,
	"texts" jsonb NOT NULL
);
--> statement-breakpoint
CREATE UNIQUE INDEX "made_books_key" ON "bookduet_own"."made_books" USING btree ("user_id","key");