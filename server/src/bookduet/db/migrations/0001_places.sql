CREATE TABLE "bookduet_own"."places" (
	"user_id" integer NOT NULL,
	"work_id" integer NOT NULL,
	"device" text NOT NULL,
	"kind" text NOT NULL,
	"name" text NOT NULL,
	"fraction" double precision NOT NULL,
	"at" text,
	"page" integer,
	"chapter" text,
	"seen_at" timestamp with time zone NOT NULL,
	CONSTRAINT "places_user_id_work_id_device_kind_pk" PRIMARY KEY("user_id","work_id","device","kind")
);
--> statement-breakpoint
ALTER TABLE "bookduet_own"."places" ADD CONSTRAINT "places_work_id_works_id_fk" FOREIGN KEY ("work_id") REFERENCES "bookduet_own"."works"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "places_work_idx" ON "bookduet_own"."places" USING btree ("work_id");