CREATE SCHEMA "bookduet_own";
--> statement-breakpoint
CREATE TABLE "bookduet_own"."asked" (
	"source" text NOT NULL,
	"question" text NOT NULL,
	"at" timestamp with time zone NOT NULL,
	CONSTRAINT "asked_source_question_pk" PRIMARY KEY("source","question")
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."author_names" (
	"key" text PRIMARY KEY NOT NULL,
	"author_id" integer NOT NULL,
	"name" text NOT NULL,
	"sound" text NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."authors" (
	"id" serial PRIMARY KEY NOT NULL,
	"name" text NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."choices" (
	"user_id" integer NOT NULL,
	"source" text NOT NULL,
	"on" boolean,
	"country" text,
	"token" text,
	CONSTRAINT "choices_user_id_source_pk" PRIMARY KEY("user_id","source")
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."facts" (
	"work_id" integer NOT NULL,
	"source" text NOT NULL,
	"country" text DEFAULT '' NOT NULL,
	"value" real,
	"out_of" smallint,
	"ratings" integer DEFAULT 0 NOT NULL,
	"readers" integer,
	"address" text,
	"depth" smallint NOT NULL,
	"at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "facts_work_id_source_country_pk" PRIMARY KEY("work_id","source","country")
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."isbns" (
	"isbn" text PRIMARY KEY NOT NULL,
	"work_id" integer NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."lists" (
	"source" text NOT NULL,
	"country" text NOT NULL,
	"id" text NOT NULL,
	"name" text NOT NULL,
	"place" integer NOT NULL,
	"works" integer[] NOT NULL,
	"at" timestamp with time zone NOT NULL,
	CONSTRAINT "lists_source_country_id_pk" PRIMARY KEY("source","country","id")
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."live_lib_pages" (
	"key" bigint PRIMARY KEY NOT NULL,
	"id" bigint NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."narrations" (
	"work_id" integer NOT NULL,
	"source" text NOT NULL,
	"country" text DEFAULT '' NOT NULL,
	"id" text NOT NULL,
	"narrator" text NOT NULL,
	"value" real NOT NULL,
	"out_of" smallint NOT NULL,
	"ratings" integer NOT NULL,
	"minutes" integer,
	"shop" text,
	CONSTRAINT "narrations_work_id_source_country_id_pk" PRIMARY KEY("work_id","source","country","id")
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."open_library_counts" (
	"id" integer PRIMARY KEY NOT NULL,
	"average" real NOT NULL,
	"ratings" integer NOT NULL,
	"readers" integer NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."readers" (
	"user_id" integer PRIMARY KEY NOT NULL,
	"country" text NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."work_ids" (
	"source" text NOT NULL,
	"id" text NOT NULL,
	"work_id" integer NOT NULL,
	CONSTRAINT "work_ids_source_id_pk" PRIMARY KEY("source","id")
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."work_names" (
	"work_id" integer NOT NULL,
	"key" text NOT NULL,
	"title" text NOT NULL,
	"author" text NOT NULL,
	"language" text,
	CONSTRAINT "work_names_work_id_key_pk" PRIMARY KEY("work_id","key")
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."works" (
	"id" serial PRIMARY KEY NOT NULL,
	"same_as" integer,
	"known" boolean DEFAULT false NOT NULL,
	"title" text NOT NULL,
	"author" text NOT NULL,
	"author_id" integer,
	"language" text,
	"languages" text[] DEFAULT '{}'::text[] NOT NULL,
	"year" integer,
	"series" jsonb DEFAULT '{}'::jsonb NOT NULL,
	"series_keys" text[] DEFAULT '{}'::text[] NOT NULL,
	"number" real,
	"genres" text[] DEFAULT '{}'::text[] NOT NULL,
	"texts" jsonb DEFAULT '{}'::jsonb NOT NULL,
	"pages" integer,
	"cover" text,
	"audio" boolean DEFAULT false NOT NULL,
	"minutes" integer,
	"alike" integer[]
);
--> statement-breakpoint
ALTER TABLE "bookduet_own"."author_names" ADD CONSTRAINT "author_names_author_id_authors_id_fk" FOREIGN KEY ("author_id") REFERENCES "bookduet_own"."authors"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "bookduet_own"."facts" ADD CONSTRAINT "facts_work_id_works_id_fk" FOREIGN KEY ("work_id") REFERENCES "bookduet_own"."works"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "bookduet_own"."isbns" ADD CONSTRAINT "isbns_work_id_works_id_fk" FOREIGN KEY ("work_id") REFERENCES "bookduet_own"."works"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "bookduet_own"."narrations" ADD CONSTRAINT "narrations_work_id_works_id_fk" FOREIGN KEY ("work_id") REFERENCES "bookduet_own"."works"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "bookduet_own"."work_ids" ADD CONSTRAINT "work_ids_work_id_works_id_fk" FOREIGN KEY ("work_id") REFERENCES "bookduet_own"."works"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "bookduet_own"."work_names" ADD CONSTRAINT "work_names_work_id_works_id_fk" FOREIGN KEY ("work_id") REFERENCES "bookduet_own"."works"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "bookduet_own"."works" ADD CONSTRAINT "works_author_id_authors_id_fk" FOREIGN KEY ("author_id") REFERENCES "bookduet_own"."authors"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "author_names_author_idx" ON "bookduet_own"."author_names" USING btree ("author_id");--> statement-breakpoint
CREATE INDEX "author_names_sound_idx" ON "bookduet_own"."author_names" USING btree ("sound");--> statement-breakpoint
CREATE INDEX "facts_source_idx" ON "bookduet_own"."facts" USING btree ("source","country");--> statement-breakpoint
CREATE INDEX "isbns_work_idx" ON "bookduet_own"."isbns" USING btree ("work_id");--> statement-breakpoint
CREATE INDEX "work_ids_work_idx" ON "bookduet_own"."work_ids" USING btree ("work_id");--> statement-breakpoint
CREATE INDEX "work_names_key_idx" ON "bookduet_own"."work_names" USING btree ("key");--> statement-breakpoint
CREATE INDEX "work_names_search_idx" ON "bookduet_own"."work_names" USING gin ("key" gin_trgm_ops);--> statement-breakpoint
CREATE INDEX "works_author_idx" ON "bookduet_own"."works" USING btree ("author_id");--> statement-breakpoint
CREATE INDEX "works_series_idx" ON "bookduet_own"."works" USING gin ("series_keys");--> statement-breakpoint
CREATE INDEX "works_genres_idx" ON "bookduet_own"."works" USING gin ("genres");--> statement-breakpoint
CREATE INDEX "works_same_idx" ON "bookduet_own"."works" USING btree ("same_as");