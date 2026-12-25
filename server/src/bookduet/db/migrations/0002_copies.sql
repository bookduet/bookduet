CREATE TABLE "bookduet_own"."copies" (
	"user_id" integer NOT NULL,
	"older" boolean NOT NULL,
	"made_at" bigint NOT NULL,
	"kept_at" timestamp with time zone NOT NULL,
	"holds" bigint NOT NULL,
	"body" "bytea" NOT NULL,
	CONSTRAINT "copies_user_id_older_pk" PRIMARY KEY("user_id","older")
);
