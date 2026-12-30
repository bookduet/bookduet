CREATE TABLE "bookduet_own"."histories" (
	"id" serial PRIMARY KEY NOT NULL,
	"user_id" integer NOT NULL,
	"format" text NOT NULL,
	"name" text NOT NULL,
	"buys" boolean DEFAULT false NOT NULL,
	"at" timestamp with time zone NOT NULL,
	"done" boolean DEFAULT false NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."past_books" (
	"id" serial PRIMARY KEY NOT NULL,
	"history_id" integer NOT NULL,
	"same" text NOT NULL,
	"title" text NOT NULL,
	"author" text NOT NULL,
	"isbn" text,
	"series" text,
	"genres" text[] DEFAULT '{}'::text[] NOT NULL,
	"started_on" date,
	"finished_on" date,
	"finished" boolean NOT NULL,
	"opened" boolean NOT NULL,
	"stars" real,
	"minutes" integer,
	"for_children" boolean NOT NULL,
	"counts" boolean NOT NULL,
	"work_id" integer,
	"maybe_id" integer,
	"settled" boolean DEFAULT false NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."past_sittings" (
	"past_id" integer NOT NULL,
	"heard" boolean NOT NULL,
	"started_at" bigint NOT NULL,
	"ended_at" bigint NOT NULL,
	"millis" integer NOT NULL,
	CONSTRAINT "past_sittings_past_id_heard_started_at_pk" PRIMARY KEY("past_id","heard","started_at")
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."tastes" (
	"user_id" integer PRIMARY KEY NOT NULL,
	"words" text DEFAULT '' NOT NULL,
	"likes" jsonb DEFAULT '[]'::jsonb NOT NULL,
	"never" jsonb DEFAULT '[]'::jsonb NOT NULL,
	"popular" smallint DEFAULT 2 NOT NULL
);
--> statement-breakpoint
ALTER TABLE "bookduet_own"."past_books" ADD CONSTRAINT "past_books_history_id_histories_id_fk" FOREIGN KEY ("history_id") REFERENCES "bookduet_own"."histories"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "bookduet_own"."past_books" ADD CONSTRAINT "past_books_work_id_works_id_fk" FOREIGN KEY ("work_id") REFERENCES "bookduet_own"."works"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "bookduet_own"."past_books" ADD CONSTRAINT "past_books_maybe_id_works_id_fk" FOREIGN KEY ("maybe_id") REFERENCES "bookduet_own"."works"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "bookduet_own"."past_sittings" ADD CONSTRAINT "past_sittings_past_id_past_books_id_fk" FOREIGN KEY ("past_id") REFERENCES "bookduet_own"."past_books"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "histories_user_idx" ON "bookduet_own"."histories" USING btree ("user_id");--> statement-breakpoint
CREATE UNIQUE INDEX "past_books_same" ON "bookduet_own"."past_books" USING btree ("history_id","same");--> statement-breakpoint
CREATE INDEX "past_books_work_idx" ON "bookduet_own"."past_books" USING btree ("work_id");