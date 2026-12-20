#!/usr/bin/env node
'use strict';

const path = require('path');
const { spawnSync } = require('child_process');
const root = path.resolve(__dirname, '../..');
const sourceRoot = path.resolve(root, '../aaharya-backend');
const modules = path.join(sourceRoot, 'node_modules');
const dotenv = require(path.join(modules, 'dotenv'));
dotenv.config({ path: path.join(sourceRoot, '.env'), quiet: true });
dotenv.config({ path: path.join(root, '.env'), quiet: true });
const { MongoClient } = require(path.join(modules, 'mongodb'));

const collectionNames = [
  'coupons','addresses','consentrecords','transactions','wishlists','invoices',
  'paymentsettings','virtualtryonrequests','sequencecounters','categories','otpsessions',
  'subcategories','reviews','supporttickets','supportattachments','brands','refunds',
  'orderstatushistories','appconfigs','appnotifications','addressphoneotpsessions',
  'users','returnrequests','products','creditnotes','orders','virtualtryonsettings',
];
const services = {
  identity: ['identity_db','identity'],
  catalog: ['catalog_db','catalog'],
  shopping: ['shopping_db','shopping'],
  orders: ['orders_db','orders'],
  payments: ['payments_db','payments'],
  notifications: ['notifications_db','notifications'],
  support: ['support_db','support'],
  assistance: ['assistance_db','assistance'],
  platform: ['platform_db','platform'],
};

function fail(message) { throw new Error(message); }
function quote(value) {
  const s = String(value);
  if (s.includes('\0')) fail('A text field contains an unsupported NUL character.');
  return "'" + s.replaceAll("'", "''") + "'";
}
function txt(v) { return v == null ? 'NULL' : quote(v); }
function num(v, fallback = null) {
  if (v == null || v === '') return fallback == null ? 'NULL' : String(fallback);
  const n = Number(v);
  return Number.isFinite(n) ? String(n) : (fallback == null ? 'NULL' : String(fallback));
}
function int(v, fallback = 0) {
  if (v == null || v === '') return String(fallback);
  const n = Number(v);
  return Number.isFinite(n) ? String(Math.trunc(n)) : String(fallback);
}
function bool(v, fallback = false) { return v == null ? (fallback ? 'TRUE' : 'FALSE') : (v ? 'TRUE' : 'FALSE'); }
function ts(v, fallback = new Date()) {
  const d = v == null ? fallback : new Date(v);
  if (Number.isNaN(d.getTime())) fail('A date value is invalid.');
  return quote(d.toISOString()) + '::timestamptz';
}
function oid(v) {
  if (v == null) return null;
  if (typeof v === 'string') return v;
  if (typeof v.toHexString === 'function') return v.toHexString();
  if (v._id != null) return oid(v._id);
  return String(v);
}
function safe(v) {
  if (v == null || typeof v === 'string' || typeof v === 'boolean') return v;
  if (typeof v === 'number') return Number.isFinite(v) ? v : null;
  if (v instanceof Date) return v.toISOString();
  if (Buffer.isBuffer(v)) return v.toString('base64');
  if (v._bsontype === 'ObjectId') return v.toHexString();
  if (v._bsontype === 'Binary') return v.value(true).toString('base64');
  if (['Decimal128','Long','Int32'].includes(v._bsontype)) return v.toString();
  if (Array.isArray(v)) return v.map(safe);
  if (typeof v === 'object') return Object.fromEntries(Object.entries(v).map(([k,x]) => [k,safe(x)]));
  return String(v);
}
function j(v) { return quote(JSON.stringify(safe(v)) ?? '{}') + '::jsonb'; }
function docj(d) { return j(d); }
function binary(v) {
  const b = Buffer.isBuffer(v) ? v : v?._bsontype === 'Binary' ? v.value(true) :
    Buffer.isBuffer(v?.buffer) ? v.buffer : typeof v === 'string' ? Buffer.from(v,'base64') : Buffer.alloc(0);
  return `decode(${quote(b.toString('base64'))}, 'base64')`;
}
function created(d) { return d.createdAt ?? d.updatedAt ?? new Date(); }
function updated(d) { return d.updatedAt ?? d.createdAt ?? new Date(); }

function insert(ctx, owner, table, columns, values, conflict = 'ON CONFLICT DO NOTHING') {
  ctx.sql[owner].push(`INSERT INTO ${table} (${columns}) VALUES (${values.join(',')}) ${conflict};`);
  ctx.expected[owner][table] = (ctx.expected[owner][table] || 0) + 1;
}
function quarantine(ctx, owner, collection, doc, reason) {
  ctx.quarantineReport.push({ owner, collection, reason });
  insert(ctx, owner, 'migration_quarantine', 'source_collection,source_id,reason,document',
    [quote(collection), quote(oid(doc._id)), quote(reason), docj(doc)]);
}

function printQuarantineReport(records) {
  if (!records.length) {
    console.log('Quarantine summary: none.');
    return;
  }
  const counts = new Map();
  for (const record of records) {
    const key = `${record.owner}.${record.collection}: ${record.reason}`;
    counts.set(key, (counts.get(key) || 0) + 1);
  }
  console.log('Quarantine summary (collection and reason only; record contents and IDs are not printed):');
  for (const [label, count] of counts) console.log(`  ${label}: ${count}`);
}

function mapDocs(ctx, d) {
  const userIds = new Set(d.users.map(x => oid(x._id)));
  const orderIds = new Set(d.orders.map(x => oid(x._id)));
  const returnIds = new Set(d.returnrequests.map(x => oid(x._id)));

  for (const x of d.users) insert(ctx,'identity','users',
    'id,email,password,name,role,phone,is_phone_verified,is_active,must_change_password,google_id,picture,is_google_user,google_emails,permissions,address,store_name,store_description,store_logo,gstin,return_window_days,fcm_tokens,created_at,updated_at',
    [txt(oid(x._id)),txt(x.email),txt(x.password),txt(x.name ?? ''),txt(x.role ?? 'customer'),txt(x.phone),
      bool(x.isPhoneVerified),bool(x.isActive,true),bool(x.mustChangePassword),txt(x.googleId),txt(x.picture),
      bool(x.isGoogleUser),j(x.googleEmails ?? []),j(x.permissions ?? []),txt(x.address),txt(x.storeName),
      txt(x.storeDescription),txt(x.storeLogo),txt(x.gstin),num(x.returnWindowDays),j(x.fcmTokens ?? []),
      ts(created(x)),ts(updated(x))]);
  for (const x of d.otpsessions) insert(ctx,'identity','otp_sessions',
    'phone,otp_hash,expires_at,last_sent_at,attempts,whatsapp_message_id,whatsapp_delivery_status,whatsapp_status_timestamp,whatsapp_failure_code,whatsapp_failure_title,whatsapp_failure_details',
    [txt(x.phone),txt(x.otpHash),ts(x.expiresAt),ts(x.lastSentAt),int(x.attempts),txt(x.whatsAppMessageId),
      txt(x.whatsAppDeliveryStatus),x.whatsAppStatusTimestamp == null ? 'NULL' : ts(x.whatsAppStatusTimestamp),
      num(x.whatsAppFailureCode),txt(x.whatsAppFailureTitle),txt(x.whatsAppFailureDetails)]);
  for (const x of d.addresses) {
    if (!userIds.has(oid(x.userId))) { quarantine(ctx,'identity','addresses',x,'userId does not match a migrated user'); continue; }
    insert(ctx,'identity','addresses','id,user_id,data,is_default,created_at,updated_at',
      [txt(oid(x._id)),txt(oid(x.userId)),docj(x),bool(x.isDefault),ts(created(x)),ts(updated(x))]);
  }
  for (const x of d.addressphoneotpsessions) insert(ctx,'identity','address_otp_sessions',
    'user_id,phone,otp_hash,expires_at,last_sent_at,verified_at,attempts',
    [txt(oid(x.userId)),txt(x.phone),txt(x.otpHash),ts(x.expiresAt),ts(x.lastSentAt),
      x.verifiedAt == null ? 'NULL' : ts(x.verifiedAt),int(x.attempts)]);
  for (const x of d.consentrecords) insert(ctx,'identity','consent_records',
    'id,user_id,client_id,policy_version,accepted,accepted_at,platform,ip_address,user_agent',
    [txt(oid(x._id)),txt(oid(x.userId)),txt(x.clientId),txt(x.policyVersion),bool(x.accepted),
      ts(x.acceptedAt ?? created(x)),txt(x.platform),txt(x.ipAddress),txt(x.userAgent)]);

  for (const [x,kind] of [
    ...d.categories.map(x=>[x,'category']), ...d.subcategories.map(x=>[x,'subcategory']),
    ...d.brands.map(x=>[x,'brand']), ...d.products.map(x=>[x,'product']),
  ]) {
    const product = kind === 'product';
    const subcategory = kind === 'subcategory';
    insert(ctx,'catalog','catalog_entries',
      'id,kind,slug,name,category_id,subcategory_id,brand_id,seller_id,price,stock,rating,review_count,discount,active,featured,new_arrival,approval,data,created_at,updated_at',
      [txt(oid(x._id)),txt(kind),txt(x.slug),txt(x.name ?? ''),
        txt(product || subcategory ? oid(x.category) : null),txt(product ? oid(x.subCategory) : null),
        txt(product ? oid(x.brand) : null),txt(product ? oid(x.seller) : null),num(product ? x.price : null),
        int(product ? x.stock : 0),num(product ? x.rating : 0,0),int(product ? x.reviewCount : 0),
        num(product ? x.discount : 0,0),bool(x.isActive,true),bool(x.isFeatured),bool(x.isNewArrival),
        txt(product ? x.approvalStatus : null),docj(x),ts(created(x)),ts(updated(x))]);
  }
  for (const x of d.reviews) {
    if (!x.order) { quarantine(ctx,'catalog','reviews',x,'review has no orderId required by product_reviews'); continue; }
    insert(ctx,'catalog','product_reviews','id,product_id,user_id,order_id,rating,title,comment,images,created_at,updated_at',
      [txt(oid(x._id)),txt(oid(x.product)),txt(oid(x.user)),txt(oid(x.order)),int(x.rating,1),
        txt(x.title),txt(x.comment),j(x.images ?? []),ts(created(x)),ts(updated(x))]);
  }

  for (const x of d.coupons) insert(ctx,'shopping','coupons',
    'id,code,description,discount_type,discount_value,min_order_value,max_discount,usage_limit,used_count,valid_from,valid_until,active,created_at,updated_at',
    [txt(oid(x._id)),txt(x.code),txt(x.description),txt(x.discountType ?? 'fixed'),num(x.discountValue,0),
      num(x.minOrderValue,0),num(x.maxDiscount),int(x.usageLimit,1),int(x.usedCount),
      x.validFrom == null ? 'NULL' : ts(x.validFrom),x.validUntil == null ? 'NULL' : ts(x.validUntil),
      bool(x.isActive,true),ts(created(x)),ts(updated(x))]);
  const goodLists = d.wishlists.filter(x=>userIds.has(oid(x.user)));
  for (const x of d.wishlists.filter(x=>!userIds.has(oid(x.user))))
    quarantine(ctx,'shopping','wishlists',x,'user does not match a migrated user');
  const wishlistUsers = new Set();
  for (const x of goodLists) {
    const uid=oid(x.user);
    if (!wishlistUsers.has(uid)) { insert(ctx,'shopping','wishlist_users','user_id',[txt(uid)]); wishlistUsers.add(uid); }
    for (const item of x.items ?? []) insert(ctx,'shopping','wishlist_items','user_id,product_id,added_at',
      [txt(uid),txt(oid(item.product)),ts(item.addedAt ?? created(x))]);
  }

  for (const x of d.orders) insert(ctx,'orders','orders',
    'id,customer_id,seller_id,status,saga_state,request_key,request_hash,total_amount,data,created_at,updated_at',
    [txt(oid(x._id)),txt(oid(x.customer)),txt(oid(x.seller)),txt(x.status ?? 'placed'),txt('LEGACY_MIGRATED'),
      'NULL','NULL',num(x.totalAmount,0),docj(x),ts(created(x)),ts(updated(x))]);
  for (const x of d.orderstatushistories) {
    if (!orderIds.has(oid(x.order))) { quarantine(ctx,'orders','orderstatushistories',x,'order reference is unresolved'); continue; }
    insert(ctx,'orders','order_status_history','id,order_id,from_status,to_status,actor_id,created_at',
      [txt(oid(x._id)),txt(oid(x.order)),txt(x.fromStatus),txt(x.toStatus ?? 'unknown'),txt(oid(x.actorId)),ts(created(x))]);
  }
  for (const x of d.invoices) {
    if (!orderIds.has(oid(x.order))) { quarantine(ctx,'orders','invoices',x,'order reference is unresolved'); continue; }
    insert(ctx,'orders','invoices','id,order_id,number,data,created_at',
      [txt(oid(x._id)),txt(oid(x.order)),txt(x.invoiceNumber ?? oid(x._id)),docj(x),ts(created(x))]);
  }
  const goodReturns=d.returnrequests.filter(x=>orderIds.has(oid(x.order)));
  for (const x of d.returnrequests.filter(x=>!orderIds.has(oid(x.order))))
    quarantine(ctx,'orders','returnrequests',x,'order reference is unresolved');
  const goodReturnIds=new Set(goodReturns.map(x=>oid(x._id)));
  for (const x of goodReturns) insert(ctx,'orders','returns','id,order_id,status,data,created_at,updated_at',
    [txt(oid(x._id)),txt(oid(x.order)),txt(x.status ?? 'requested'),docj(x),ts(created(x)),ts(updated(x))]);
  for (const x of d.creditnotes) {
    if (!orderIds.has(oid(x.order))) { quarantine(ctx,'orders','creditnotes',x,'order reference is unresolved'); continue; }
    insert(ctx,'orders','credit_notes','id,order_id,return_id,number,data,created_at',
      [txt(oid(x._id)),txt(oid(x.order)),txt(oid(x.returnRequest)),txt(x.creditNoteNumber ?? oid(x._id)),docj(x),ts(created(x))]);
  }
  for (const x of d.refunds) {
    const order=oid(x.order), ret=oid(x.returnRequest);
    if (!orderIds.has(order) || !goodReturnIds.has(ret)) {
      quarantine(ctx,'orders','refunds',x,'order or return reference is unresolved'); continue;
    }
    insert(ctx,'orders','return_refunds','id,return_id,order_id,data,created_at',
      [txt(oid(x._id)),txt(ret),txt(order),docj(x),ts(created(x))]);
  }
  for (const x of d.sequencecounters) insert(ctx,'orders','sequence_counters','name,value',[txt(x.key),int(x.seq)]);

  for (const x of d.transactions) insert(ctx,'payments','payment_transactions',
    'id,gateway_id,order_id,customer_id,request_key,amount,currency,status,payment_id,customer_name,customer_phone,customer_email,raw_response,created_at,updated_at',
    [txt(oid(x._id)),txt(x.orderId ?? oid(x._id)),txt(oid(x.order)),txt(oid(x.customer)),txt(x.idempotencyKey),
      num(x.amount,0),txt(x.currency ?? 'INR'),txt(x.status ?? 'processing'),txt(x.paymentId),
      txt(x.customerName),txt(x.customerPhone),txt(x.customerEmail),x.rawResponse == null ? 'NULL' : j(x.rawResponse),
      ts(created(x)),ts(updated(x))]);
  for (const x of d.paymentsettings) {
    const settings={codEnabled:x.codEnabled??true,onlinePaymentEnabled:x.onlinePaymentEnabled??true,
      codMinAmount:x.codMinAmount??0,codMaxAmount:x.codMaxAmount??0,businessName:x.businessName??'',
      businessAddress:x.businessAddress??'',gstin:x.gstin??'',homeState:x.homeState??'Telangana',
      returnWindowDays:x.returnWindowDays??7};
    insert(ctx,'payments','payment_settings','id,data,version',['1',j(settings),'0'],
      "ON CONFLICT(id) DO UPDATE SET data=EXCLUDED.data WHERE payment_settings.data->>'codEnabled'='true' AND payment_settings.data->>'onlinePaymentEnabled'='true' AND payment_settings.data->>'businessName'=''");
  }

  for (const x of d.appnotifications) insert(ctx,'notifications','notifications',
    'id,user_id,title,body,type,order_id,product_id,data,read,created_at,updated_at',
    [txt(oid(x._id)),txt(oid(x.user)),txt(x.title??''),txt(x.body??''),txt(x.type??'order_status'),
      txt(x.orderId),txt(x.productId),j(x.data??{}),bool(x.read),ts(created(x)),ts(updated(x))]);
  for (const x of d.users) for (const token of new Set(x.fcmTokens??[]))
    if (token) insert(ctx,'notifications','device_tokens','user_id,token',[txt(oid(x._id)),txt(token)]);

  for (const x of d.supporttickets) insert(ctx,'support','support_tickets',
    'id,reference,customer_id,status,category,priority,data,created_at,updated_at',
    [txt(oid(x._id)),txt(x.ticketId??oid(x._id)),txt(oid(x.customer)),txt(x.status??'NEW'),
      txt(x.category??'GENERAL'),txt(x.priority??'MEDIUM'),docj(x),ts(created(x)),ts(updated(x))]);
  for (const x of d.supportattachments) insert(ctx,'support','support_attachments',
    'id,ticket_id,filename,content_type,data,created_at',
    [txt(oid(x._id)),txt(oid(x.ticket)),txt(x.filename??'attachment'),txt(x.contentType??'application/octet-stream'),
      binary(x.data),ts(created(x))]);

  for (const x of d.virtualtryonsettings) insert(ctx,'assistance','virtual_try_on_settings',
    'setting_key,daily_limit,image_retention_hours,updated_at',
    [txt(x.key??'global'),int(x.dailyLimit,3),int(x.imageRetentionHours,1),ts(updated(x))],
    'ON CONFLICT(setting_key) DO UPDATE SET daily_limit=EXCLUDED.daily_limit,image_retention_hours=EXCLUDED.image_retention_hours,updated_at=EXCLUDED.updated_at WHERE virtual_try_on_settings.daily_limit=3 AND virtual_try_on_settings.image_retention_hours=1');
  for (const x of d.virtualtryonrequests) insert(ctx,'assistance','virtual_try_on_requests',
    'id,user_id,product_id,status,result_image_url,error_message,created_at,updated_at',
    [txt(oid(x._id)),txt(oid(x.user)),txt(oid(x.product)),txt(x.status??'PROCESSING'),
      txt(x.resultImageUrl),txt(x.errorMessage),ts(created(x)),ts(updated(x))]);
  for (const x of d.appconfigs) insert(ctx,'platform','app_configs',
    'id,key,android_min_version_code,android_latest_version_code,android_latest_version_name,force_update,update_title,update_message,play_store_url,created_at,updated_at',
    [txt(oid(x._id)),txt(x.key??'android_version'),int(x.androidMinVersionCode,1),int(x.androidLatestVersionCode,1),
      txt(x.androidLatestVersionName??'1.0.0'),bool(x.forceUpdate,true),txt(x.updateTitle??''),
      txt(x.updateMessage??''),txt(x.playStoreUrl??''),ts(created(x)),ts(updated(x))]);
}

function psql(database, role, sql) {
  const r=spawnSync('docker',['compose','exec','-T','postgres','psql','-X','-q','-v','ON_ERROR_STOP=1',
    '-U',role,'-d',database,'-A','-t'],{cwd:root,input:sql,encoding:'utf8',maxBuffer:64*1024*1024});
  if (r.error || r.status!==0) fail(`PostgreSQL operation failed for ${database}; the current transaction was rolled back.`);
  return (r.stdout??'').trim();
}

async function main() {
  if (!process.env.MONGODB_URI) fail('MONGODB_URI is missing from the existing backend environment.');
  if (!process.env.DB_PASSWORD) fail('DB_PASSWORD is missing from the Java services environment.');
  const client=new MongoClient(process.env.MONGODB_URI,{serverSelectionTimeoutMS:15000,appName:'aaharya-postgres-backfill'});
  await client.connect();
  try {
    const mongo=client.db(), docs={};
    for (const n of collectionNames) docs[n]=await mongo.collection(n).find({}).toArray();
    const ctx={sql:Object.fromEntries(Object.keys(services).map(k=>[k,[]])),
      expected:Object.fromEntries(Object.keys(services).map(k=>[k,{}])),quarantineReport:[]};
    mapDocs(ctx,docs);
    const tables={
      identity:['users','otp_sessions','addresses','address_otp_sessions','consent_records','migration_quarantine'],
      catalog:['catalog_entries','product_reviews','inventory_reservations','migration_quarantine'],
      shopping:['coupons','wishlist_users','wishlist_items','coupon_redemptions','migration_quarantine'],
      orders:['orders','order_status_history','invoices','returns','credit_notes','sequence_counters','return_refunds','migration_quarantine'],
      payments:['payment_settings','payment_transactions','payment_refunds'],
      notifications:['device_tokens','notifications','push_deliveries'],
      support:['support_tickets','support_attachments'],
      assistance:['virtual_try_on_settings','virtual_try_on_requests'],
      platform:['app_configs'],
    };
    console.log(`Mongo source ${mongo.databaseName}: read ${collectionNames.length} collections.`);
    console.log(`Unresolved-reference records will be preserved in quarantine: ${ctx.quarantineReport.length}.`);
    printQuarantineReport(ctx.quarantineReport);
    const dryRun=process.argv.includes('--dry-run');
    const verifyOnly=process.argv.includes('--verify-only');
    if(dryRun&&verifyOnly) fail('Choose either --dry-run or --verify-only.');
    if(verifyOnly) console.log('Verification mode: PostgreSQL will be queried read-only; no rows will be written.');
    if (dryRun) {
      for (const [key,[database]] of Object.entries(services)) {
        console.log(`${database}: ${ctx.sql[key].length} idempotent insert statements prepared.`);
        for (const [table,count] of Object.entries(ctx.expected[key])) console.log(`  ${table}: ${count}`);
      }
      console.log('Dry run complete; no PostgreSQL data was changed.');
      return;
    }
    for (const [key,[database,role]] of Object.entries(services)) {
      if (!verifyOnly && ctx.sql[key].length) psql(database,role,`BEGIN;\n${ctx.sql[key].join('\n')}\nCOMMIT;\n`);
      const select=tables[key].map(t=>`SELECT ${quote(t)} || '|' || count(*)::text FROM ${t};`).join('\n');
      const out=psql(database,role,`BEGIN READ ONLY;\n${select}\nCOMMIT;\n`);
      const found=new Map(out.split('\n').filter(Boolean).map(s=>{const i=s.lastIndexOf('|');return [s.slice(0,i),Number(s.slice(i+1))];}));
      const bad=[];
      for (const table of tables[key]) {
        const expected=ctx.expected[key][table]??0, actual=found.get(table);
        console.log(`${database}.${table}: ${actual??'missing'} rows (expected ${expected}).`);
        if (actual!==expected) bad.push(table);
      }
      if (bad.length) fail(`Count reconciliation mismatch in ${database}: ${bad.join(', ')}.`);
    }
    console.log(verifyOnly
      ? 'Source-to-PostgreSQL count verification completed. Neither database was changed.'
      : 'Backfill and count reconciliation completed. MongoDB source remained read-only.');
  } finally { await client.close(); }
}
main().catch(e=>{console.error(e.message||'Backfill failed.');process.exitCode=1;});
