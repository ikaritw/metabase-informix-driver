(ns metabase.driver.informix
  "Driver for IBM Informix databases."
  (:require
   [clojure.java.jdbc :as jdbc]
   [clojure.string :as str]
   [honey.sql :as sql]
   [honey.sql.helpers :as sql.helpers]
   [metabase.driver :as driver]
   [metabase.driver-api.core :as driver-api]
   [metabase.driver.sql :as driver.sql]
   [metabase.driver.sql-jdbc :as sql-jdbc]
   [metabase.driver.sql-jdbc.common :as sql-jdbc.common]
   [metabase.driver.sql-jdbc.connection :as sql-jdbc.conn]
   [metabase.driver.sql-jdbc.execute :as sql-jdbc.execute]
   [metabase.driver.sql-jdbc.sync :as sql-jdbc.sync]
   [metabase.driver.sql.query-processor :as sql.qp]
   [metabase.driver.sql.util :as sql.u]
   [metabase.util.honey-sql-2 :as h2x]
   [metabase.util.log :as log])
  (:import
   (java.sql Connection ResultSet Time)
   (java.time LocalDate LocalDateTime LocalTime)))

(set! *warn-on-reflection* true)

;;; ------------------------------------------------ Driver Registration -------------------------------------------------

(driver/register! :informix, :parent #{:sql-jdbc})

;;; ------------------------------------------------- Feature Support ----------------------------------------------------

(doseq [[feature supported?] {:case-sensitivity-string-filter-options true
                               :connection-impersonation               false
                               :datetime-diff                          true
                               :now                                    true
                               :regex                                  false
                               :test/jvm-timezone-setting              false
                               :metadata/table-existence-check         true}]
  (defmethod driver/database-supports? [:informix feature] [_driver _feature _db] supported?))

(defmethod driver/db-start-of-week :informix
  [_]
  :sunday)

(defmethod driver/prettify-native-form :informix
  [_ native-form]
  (sql.u/format-sql-and-fix-params :ansi native-form))

;;; ------------------------------------------------ Type Mappings -------------------------------------------------------

;; See: https://www.ibm.com/docs/en/informix-servers/14.10?topic=types-data-type-conversions
(defmethod sql-jdbc.sync/database-type->base-type :informix
  [_ column-type]
  ({:smallint           :type/Integer
    :int                :type/Integer
    :integer            :type/Integer
    :serial             :type/Integer
    :bigint             :type/BigInteger
    :int8               :type/BigInteger
    :bigserial          :type/BigInteger
    :serial8            :type/BigInteger
    :decimal            :type/Decimal
    :numeric            :type/Decimal
    :money              :type/Decimal
    :float              :type/Float
    :smallfloat         :type/Float
    :real               :type/Float
    :double             :type/Float
    :char               :type/Text
    :character          :type/Text
    :varchar            :type/Text
    :lvarchar           :type/Text
    :nchar              :type/Text
    :nvarchar           :type/Text
    :text               :type/Text
    :clob               :type/Text
    :byte               :type/Binary
    :blob               :type/Binary
    :date               :type/Date
    :datetime           :type/DateTime
    :interval           :type/Time
    :boolean            :type/Boolean
    (keyword "datetime year to second")     :type/DateTime
    (keyword "datetime year to fraction")   :type/DateTime
    (keyword "interval day to second")      :type/Time} column-type))

(defmulti ^:private type->database-type
  {:arglists '([type])}
  identity)

(defmethod type->database-type :type/Boolean [_] [:boolean])
(defmethod type->database-type :type/Date [_] [:date])
(defmethod type->database-type :type/DateTime [_] [:datetime [:raw "year to second"]])
(defmethod type->database-type :type/Decimal [_] [:decimal])
(defmethod type->database-type :type/Float [_] [:float])
(defmethod type->database-type :type/Integer [_] [:integer])
(defmethod type->database-type :type/BigInteger [_] [:bigint])
(defmethod type->database-type :type/Text [_] [:lvarchar 255])
(defmethod type->database-type :type/Time [_] [:interval [:raw "day to second"]])

(defmethod driver/type->database-type :informix
  [_driver base-type]
  (type->database-type base-type))

;;; ------------------------------------------------ Connection Details --------------------------------------------------

;; jdbc:informix-sqli://host:port/database:INFORMIXSERVER=server_name;DB_LOCALE=zh_TW.57352;CLIENT_LOCALE=zh_TW.57352
;; jdbc:informix-sqli://host:port/database:INFORMIXSERVER=server_name;INFORMIXCONTIME=10;GL_DATE=%Y/%m/%d;IFX_USE_STRENC=true
(defmethod sql-jdbc.conn/connection-details->spec :informix
  [_ {:keys [host port dbname server user password additional-options]
      :or   {host "localhost", port 1526, dbname "informix", server "on_tcp", user "informix", password "informix"}
      :as   details}]
  ;; 建立基礎連線屬性
  ;;(log/info "Informix connection details:" details)
  (let [base-subname (str "//" host ":" port "/" dbname ":INFORMIXSERVER=" server)
        full-subname (if (and additional-options (not (str/blank? additional-options)))
                       (str base-subname ";" additional-options)
                       base-subname)
        connection-spec {:classname   "com.informix.jdbc.IfxDriver"
                        :subprotocol "informix-sqli"
                        :subname     full-subname
                        :user        user
                        :password    password}]
    (log/info "Informix JDBC URL:" (str "jdbc:" (:subprotocol connection-spec) ":" (:subname connection-spec)))
    connection-spec))

;;; ------------------------------------------------ Test Connection -----------------------------------------------------

;; Informix requires a FROM clause in SELECT statements, so override the default can-connect? test
(defmethod driver/can-connect? :informix
  [driver details]
  (sql-jdbc.conn/with-connection-spec-for-testing-connection [jdbc-spec [driver details]]
    (let [[first-row] (jdbc/query jdbc-spec ["SELECT FIRST 1 tabid FROM systables"])
          [result]    (vals first-row)]
      (number? result))))

;;; ------------------------------------------------ SQL Generation ------------------------------------------------------

(defmethod sql.qp/quote-style :informix
  [_]
  :ansi)

;;; ------------------------------------------------ Date Functions ------------------------------------------------------

;; Informix uses different date functions than SQL Server
;; See: https://www.ibm.com/docs/en/informix-servers/14.10?topic=functions-date-time

(defmethod sql.qp/date [:informix :default]
  [_driver _unit expr]
  expr)

(defmethod sql.qp/date [:informix :second-of-minute]
  [_driver _unit expr]
  [:second expr])

(defmethod sql.qp/date [:informix :minute]
  [_driver _unit expr]
  (h2x/->datetime [:extend expr [:raw "year to minute"]]))

(defmethod sql.qp/date [:informix :minute-of-hour]
  [_driver _unit expr]
  [:minute expr])

(defmethod sql.qp/date [:informix :hour]
  [_driver _unit expr]
  (h2x/->datetime [:extend expr [:raw "year to hour"]]))

(defmethod sql.qp/date [:informix :hour-of-day]
  [_driver _unit expr]
  [:hour expr])

(defmethod sql.qp/date [:informix :day]
  [_driver _unit expr]
  [:date expr])

(defmethod sql.qp/date [:informix :day-of-week]
  [_driver _unit expr]
  (sql.qp/adjust-day-of-week :informix [:weekday expr]))

(defmethod sql.qp/date [:informix :day-of-month]
  [_driver _unit expr]
  [:day expr])

(defmethod sql.qp/date [:informix :day-of-year]
  [_driver _unit expr]
  ;; Informix doesn't have a direct day-of-year function
  ;; Calculate: current_date - first_day_of_year + 1
  (h2x/+ (h2x/- [:date expr]
                [:mdy 1 1 [:year expr]])
         1))

(defmethod sql.qp/date [:informix :week]
  [driver _ expr]
  (sql.qp/adjust-start-of-week
   driver
   (fn [expr]
     ;; Get the date of the first day of the week
     (h2x/- [:date expr]
            (h2x/- [:weekday expr] 1)))
   expr))

(defmethod sql.qp/date [:informix :month]
  [_driver _unit expr]
  [:extend expr [:raw "year to month"]])

(defmethod sql.qp/date [:informix :month-of-year]
  [_driver _unit expr]
  [:month expr])

(defmethod sql.qp/date [:informix :quarter]
  [_driver _unit expr]
  ;; Informix doesn't have a quarter function
  ;; Use: MDY((((MONTH(date) - 1) / 3) * 3) + 1, 1, YEAR(date))
  [:mdy
   (h2x/+ (h2x/* (h2x// (h2x/- [:month expr] 1) 3) 3) 1)
   1
   [:year expr]])

(defmethod sql.qp/date [:informix :quarter-of-year]
  [_driver _unit expr]
  (h2x/+ (h2x// (h2x/- [:month expr] 1) 3) 1))

(defmethod sql.qp/date [:informix :year]
  [_driver _unit expr]
  [:extend expr [:raw "year to year"]])

(defmethod sql.qp/date [:informix :year-of-era]
  [_driver _unit expr]
  [:year expr])

;;; ------------------------------------------------ Add Interval --------------------------------------------------------

(defmethod sql.qp/add-interval-honeysql-form :informix
  [_ hsql-form amount unit]
  ;; Informix uses interval arithmetic
  ;; e.g., date_col + INTERVAL(5) DAY TO DAY
  (let [interval-unit (case unit
                        :second  "SECOND"
                        :minute  "MINUTE"
                        :hour    "HOUR"
                        :day     "DAY"
                        :week    "DAY"  ; multiply by 7
                        :month   "MONTH"
                        :quarter "MONTH" ; multiply by 3
                        :year    "YEAR")]
    (h2x/+ hsql-form
           [:raw (format "INTERVAL(%d) %s TO %s"
                         (case unit
                           :week    (* amount 7)
                           :quarter (* amount 3)
                           amount)
                         interval-unit
                         interval-unit)])))

;;; ------------------------------------------------ Current Datetime ----------------------------------------------------

(defmethod sql.qp/current-datetime-honeysql-form :informix
  [_]
  (h2x/with-database-type-info :%current "datetime year to second"))

;;; ------------------------------------------------ LIMIT/OFFSET --------------------------------------------------------

(defmethod sql.qp/apply-top-level-clause [:informix :limit]
  [_driver _top-level-clause honeysql-form {value :limit}]
  ;; Informix uses FIRST n syntax
  (-> honeysql-form
      (dissoc :select)
      (assoc :select (into [[:raw (format "FIRST %d" value)]]
                           (:select honeysql-form)))))

(defmethod sql.qp/apply-top-level-clause [:informix :page]
  [_driver _top-level-clause honeysql-form {{:keys [items page]} :page}]
  ;; Informix uses SKIP n FIRST m syntax
  (-> honeysql-form
      (dissoc :select)
      (assoc :select (into [[:raw (format "SKIP %d FIRST %d"
                                          (* items (dec page))
                                          items)]]
                           (:select honeysql-form)))))

;;; ------------------------------------------------ Excluded Schemas ----------------------------------------------------

(defmethod sql-jdbc.sync/excluded-schemas :informix
  [_]
  #{"sysmaster" "sysutils" "sysuser" "sysadmin"})

;;; ------------------------------------------------ String Functions ----------------------------------------------------

(defmethod sql.qp/->honeysql [:informix :substring]
  [driver [_ arg start length]]
  (if length
    [:substring (sql.qp/->honeysql driver arg)
                (sql.qp/->honeysql driver start)
                (sql.qp/->honeysql driver length)]
    [:substring (sql.qp/->honeysql driver arg)
                (sql.qp/->honeysql driver start)]))

(defmethod sql.qp/->honeysql [:informix :length]
  [driver [_ arg]]
  [:length (sql.qp/->honeysql driver arg)])

(defmethod sql.qp/->honeysql [:informix :upper]
  [driver [_ arg]]
  [:upper (sql.qp/->honeysql driver arg)])

(defmethod sql.qp/->honeysql [:informix :lower]
  [driver [_ arg]]
  [:lower (sql.qp/->honeysql driver arg)])

;;; ------------------------------------------------ Math Functions ------------------------------------------------------

(defmethod sql.qp/->honeysql [:informix :ceil]
  [driver [_ arg]]
  [:ceil (sql.qp/->honeysql driver arg)])

(defmethod sql.qp/->honeysql [:informix :floor]
  [driver [_ arg]]
  [:floor (sql.qp/->honeysql driver arg)])

(defmethod sql.qp/->honeysql [:informix :round]
  [driver [_ arg precision]]
  (if precision
    [:round (sql.qp/->honeysql driver arg) (sql.qp/->honeysql driver precision)]
    [:round (sql.qp/->honeysql driver arg)]))

(defmethod sql.qp/->honeysql [:informix :power]
  [driver [_ arg power]]
  [:pow (sql.qp/->honeysql driver arg) (sql.qp/->honeysql driver power)])

(defmethod sql.qp/->honeysql [:informix :sqrt]
  [driver [_ arg]]
  [:sqrt (sql.qp/->honeysql driver arg)])

(defmethod sql.qp/->honeysql [:informix :abs]
  [driver [_ arg]]
  [:abs (sql.qp/->honeysql driver arg)])

;;; ------------------------------------------------ Aggregation Functions -----------------------------------------------

(defmethod sql.qp/->honeysql [:informix :stddev]
  [driver [_ field]]
  [:stddev (sql.qp/->honeysql driver field)])

(defmethod sql.qp/->honeysql [:informix :var]
  [driver [_ field]]
  [:variance (sql.qp/->honeysql driver field)])

;;; ------------------------------------------------ Boolean Handling ----------------------------------------------------

;; Informix supports boolean type (since version 12.10)
(defmethod sql.qp/->honeysql [:informix Boolean]
  [_ bool]
  [:inline (if bool true false)])

;;; ------------------------------------------------ Database Timezone ---------------------------------------------------

(defmethod driver/db-default-timezone :informix
  [driver database]
  (sql-jdbc.execute/do-with-connection-with-options
   driver database nil
   (fn [^Connection conn]
     (with-open [stmt (.prepareStatement conn "SELECT DBINFO('utc_to_datetime', 0) FROM systables WHERE tabid=1;")
                 rset (.executeQuery stmt)]
       (when (.next rset)
         ;; Informix doesn't have built-in timezone offset query
         ;; Return nil to use system default
         nil)))))

;;; ------------------------------------------------ Table Existence Check -----------------------------------------------

(defmethod driver/table-exists? :informix
  [driver database {:keys [schema name] :as _table}]
  (sql-jdbc.execute/do-with-connection-with-options
   driver
   database
   nil
   (fn [^Connection conn]
     (let [metadata (.getMetaData conn)
           schema-name (or schema "informix")
           table-name name]
       (with-open [rs (.getTables metadata nil schema-name table-name (into-array String ["TABLE"]))]
         (.next rs))))))

;;; ------------------------------------------------ Preprocessing -------------------------------------------------------

(defmethod sql.qp/preprocess :informix
  [driver inner-query]
  (let [parent-method (get-method sql.qp/preprocess :sql)]
    (parent-method driver inner-query)))
