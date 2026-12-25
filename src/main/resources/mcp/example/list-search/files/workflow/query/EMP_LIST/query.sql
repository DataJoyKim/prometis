SELECT emp_id, emp_name, dept_name, use_yn
  FROM emp
 WHERE (#{keyword} IS NULL OR #{keyword} = '' OR emp_name LIKE CONCAT('%', #{keyword}, '%'))
 ORDER BY emp_id
